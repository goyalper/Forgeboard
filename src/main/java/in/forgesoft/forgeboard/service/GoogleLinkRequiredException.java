package in.forgesoft.forgeboard.service;

import org.springframework.security.core.AuthenticationException;

/** The Google email already has an account, which must be opened with its password once to connect them. */
public class GoogleLinkRequiredException extends AuthenticationException {
    private final String subject;
    private final String email;

    public GoogleLinkRequiredException(String subject, String email) {
        super("Sign in with your password once to connect Google.");
        this.subject = subject;
        this.email = email;
    }

    public String getSubject() { return subject; }
    public String getEmail() { return email; }
}
