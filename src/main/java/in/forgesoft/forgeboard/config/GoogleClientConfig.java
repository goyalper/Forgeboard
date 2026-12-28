package in.forgesoft.forgeboard.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

/** Google sign-in is available only when GOOGLE_CLIENT_ID is set. */
@Configuration
@ConditionalOnExpression("'${app.google.client-id:}' != ''")
class GoogleClientConfig {
    @Bean
    ClientRegistrationRepository googleClient(@Value("${app.google.client-id}") String clientId,
                                              @Value("${app.google.client-secret:}") String clientSecret) {
        if (clientSecret.isBlank()) throw new IllegalStateException("Set GOOGLE_CLIENT_SECRET as well as GOOGLE_CLIENT_ID.");
        return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(clientId).clientSecret(clientSecret).build());
    }
}
