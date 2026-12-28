package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import in.forgesoft.forgeboard.service.AccountService;
import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.GoogleLinkRequiredException;
import in.forgesoft.forgeboard.service.LoginTarget;
import in.forgesoft.forgeboard.service.SignInService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;

/** Turns a Google sign-in into the same kind of session a password sign-in creates. */
@Component
class GoogleLogin {
    private final AccountService accounts;
    private final AppUserRepository users;
    private final SignInService signIn;
    private final CompanyCodes codes;
    private final OidcUserService google = new OidcUserService();

    GoogleLogin(AccountService accounts, AppUserRepository users, SignInService signIn, CompanyCodes codes) {
        this.accounts = accounts;
        this.users = users;
        this.signIn = signIn;
        this.codes = codes;
    }

    private static class GoogleUser extends DefaultOidcUser {
        private final AppUser account;
        /** Set when somebody already signed in used Google to connect it: true if that worked. */
        private final Boolean connected;

        GoogleUser(OidcUser user, AppUser account, Boolean connected) {
            super(user.getAuthorities(), user.getIdToken(), user.getUserInfo());
            this.account = account;
            this.connected = connected;
        }
    }

    OidcUser loadUser(OidcUserRequest request) {
        OidcUser user = google.loadUser(request);
        if (user.getEmail() == null || !Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new OAuth2AuthenticationException("email_not_verified");
        }
        AppUser signedIn = signedInAccount();
        if (signedIn != null) {
            // Never switches accounts or creates a new one from inside a signed-in session.
            return new GoogleUser(user, signedIn, accounts.connectGoogle(signedIn.getId(), user.getSubject(), user.getEmail()));
        }
        // Somebody on a company's own screen expects to join that company, not to be given a new one.
        if (googleTarget().mode() != null && accounts.isNewToGoogle(user.getSubject(), user.getEmail())) {
            throw new OAuth2AuthenticationException("no_account");
        }
        AppUser account = accounts.googleAccount(user.getSubject(), user.getEmail(), user.getFullName());
        if (!account.isEnabled()) throw new DisabledException("Account is disabled.");
        return new GoogleUser(user, account, null);
    }

    private static LoginTarget googleTarget() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? LoginTarget.remembered(attributes.getRequest().getSession(false)) : LoginTarget.remembered(null);
    }

    /** Checked again here because RevokedSessionFilter runs after the Google callback. */
    private AppUser signedInAccount() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AppUser session)) return null;
        return users.findById(session.getId()).filter(AppUser::isEnabled).filter(session::sameCredentials).orElse(null);
    }

    void onGoogleSuccess(HttpServletRequest request, HttpServletResponse response, Authentication auth) throws IOException {
        GoogleUser user = (GoogleUser) auth.getPrincipal();
        String next;
        if (user.connected == null) {
            next = enter(user.account, LoginTarget.remembered(request.getSession(false)), request, response);
        } else {
            signIn.keepSignedIn(user.account, request, response);
            next = "/?google=" + (user.connected ? "connected" : "mismatch");
        }
        response.sendRedirect(request.getContextPath() + next);
    }

    void onGoogleFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException error) throws IOException {
        String reason = "google_error";
        if (error instanceof GoogleLinkRequiredException link) {
            signIn.connectGoogleAfterSignIn(request.getSession(), link.getSubject(), link.getEmail());
            reason = "google_link";
        } else if (error instanceof OAuth2AuthenticationException oauth && "no_account".equals(oauth.getError().getErrorCode())) {
            reason = "google_unknown";
        }
        response.sendRedirect(request.getContextPath() + LoginTarget.remembered(request.getSession(false)).url(reason));
    }

    void onPasswordSuccess(HttpServletRequest request, HttpServletResponse response, Authentication auth) throws IOException {
        response.sendRedirect(request.getContextPath() + enter((AppUser) auth.getPrincipal(), LoginTarget.from(request), request, response));
    }

    void onPasswordFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException error) throws IOException {
        response.sendRedirect(request.getContextPath() + LoginTarget.from(request).url("error"));
    }

    /** Continues the sign-in, or undoes it if the account does not belong on the screen that was used. */
    private String enter(AppUser account, LoginTarget target, HttpServletRequest request, HttpServletResponse response) {
        if (codes.allows(account, target)) {
            LoginTarget.forget(request.getSession(false));
            return signIn.firstFactorPassed(account, request, response);
        }
        SecurityContextHolder.clearContext();
        request.getSession().removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return target.url("refused");
    }
}
