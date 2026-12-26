package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Ends a signed-in session as soon as its account is disabled or removed, or its password
 * or two-factor setup was changed from another session. Spring only checks these at sign-in.
 * Deliberately not a bean: Spring Boot would also register it outside the security chain.
 */
class RevokedSessionFilter extends OncePerRequestFilter {
    private final AppUserRepository users;

    RevokedSessionFilter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUser signedIn && !stillValid(signedIn)) {
            SecurityContextHolder.clearContext();
            HttpSession session = request.getSession(false);
            if (session != null) session.invalidate();
        }
        chain.doFilter(request, response);
    }

    private boolean stillValid(AppUser signedIn) {
        return users.findById(signedIn.getId())
                .filter(AppUser::isEnabled)
                .filter(signedIn::sameCredentials)
                .isPresent();
    }
}
