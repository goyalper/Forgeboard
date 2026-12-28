package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** The last step of every sign-in, whether it started with a password or with Google. */
@Service
public class SignInService {
    private static final String PENDING_LINK = SignInService.class.getName() + ".pendingLink";
    private static final String PENDING_CODE = SignInService.class.getName() + ".pendingCode";
    private static final Duration CODE_TIMEOUT = Duration.ofMinutes(10);

    private record PendingLink(String subject, String email) implements Serializable {}
    private record PendingCode(AppUser user, Instant since) implements Serializable {}

    private final AppUserRepository users;
    private final AccountService accounts;

    public SignInService(AppUserRepository users, AccountService accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    /** Remembers a Google identity to connect once this session signs in to the account with that email. */
    public void connectGoogleAfterSignIn(HttpSession session, String subject, String email) {
        session.setAttribute(PENDING_LINK, new PendingLink(subject, email));
    }

    /** Signs the user in, or holds the session back until a two-factor code is entered. Returns where to go next. */
    public String firstFactorPassed(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        if (!user.hasTwoFactor()) return finish(user, request, response);
        // Spring has already signed the session in at this point, so that has to be taken back.
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession();
        session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        session.setAttribute(PENDING_CODE, new PendingCode(user, Instant.now()));
        return "/login/verify";
    }

    /** The account waiting for a two-factor code in this session, unless it timed out or changed. */
    public Optional<AppUser> awaitingCode(HttpSession session) {
        if (session == null || !(session.getAttribute(PENDING_CODE) instanceof PendingCode pending)
                || pending.since().plus(CODE_TIMEOUT).isBefore(Instant.now())) return Optional.empty();
        return users.findById(pending.user().getId())
                .filter(AppUser::isEnabled)
                .filter(current -> current.sameCredentials(pending.user()));
    }

    public void cancelCode(HttpSession session) {
        if (session != null) session.removeAttribute(PENDING_CODE);
    }

    public String secondFactorPassed(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        cancelCode(request.getSession());
        request.changeSessionId();
        return finish(user, request, response);
    }

    /** Stores this user as the signed-in user, including after their credentials changed. */
    public void keepSignedIn(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    private String finish(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        keepSignedIn(user, request, response);
        HttpSession session = request.getSession();
        if (session.getAttribute(PENDING_LINK) instanceof PendingLink link) {
            session.removeAttribute(PENDING_LINK);
            accounts.connectGoogle(user.getId(), link.subject(), link.email());
        }
        return destination(request, response);
    }

    /** Links in emails open a task, which should survive having to sign in first. */
    private static String destination(HttpServletRequest request, HttpServletResponse response) {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        SavedRequest saved = cache.getRequest(request, response);
        cache.removeRequest(request, response);
        String[] task = saved == null ? null : saved.getParameterValues("task");
        return task != null && task.length == 1 && task[0].matches("[0-9]{1,18}") ? "/?task=" + task[0] : "/";
    }
}
