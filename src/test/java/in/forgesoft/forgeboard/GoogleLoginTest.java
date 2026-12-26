package in.forgesoft.forgeboard;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import in.forgesoft.forgeboard.service.Totp;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** Runs the whole Google redirect flow against a local stand-in for Google's token and key endpoints. */
class GoogleLoginTest extends ApiTestBase {
    private static volatile String idToken;
    private static RSAKey key;

    @TestConfiguration
    static class FakeGoogle {
        @Bean
        HttpServer googleServer() throws Exception {
            key = new RSAKeyGenerator(2048).keyID("test").generate();
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                String body = exchange.getRequestURI().getPath().equals("/keys")
                        ? new JWKSet(key.toPublicJWK()).toString()
                        : "{\"access_token\":\"x\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"id_token\":\"" + idToken + "\"}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        }

        @Bean
        ClientRegistrationRepository googleClient(HttpServer server) {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId("client").clientSecret("secret")
                    .tokenUri(base + "/token").jwkSetUri(base + "/keys").userInfoUri(null).build());
        }
    }

    /** Completes a Google sign-in in this session and returns where the browser is sent next. */
    private String google(MockHttpSession session, String subject, String email, boolean verified) throws Exception {
        String start = mvc.perform(get("/oauth2/authorization/google").session(session)).andReturn().getResponse().getRedirectedUrl();
        var params = UriComponentsBuilder.fromUriString(start).build().getQueryParams();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(),
                new JWTClaimsSet.Builder().issuer("https://accounts.google.com").audience("client").subject(subject)
                        .claim("nonce", decode(params.getFirst("nonce"))).claim("email", email)
                        .claim("email_verified", verified).claim("name", "Gina Google")
                        .issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 60_000)).build());
        jwt.sign(new RSASSASigner(key));
        idToken = jwt.serialize();
        return mvc.perform(get("/login/oauth2/code/google").session(session).param("code", "code")
                .param("state", decode(params.getFirst("state")))).andReturn().getResponse().getRedirectedUrl();
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String newEmail() {
        return "google-" + UUID.randomUUID() + "@example.com";
    }

    private int meStatus(MockHttpSession session) throws Exception {
        return call(session, "GET", "/api/me", null).getStatus();
    }

    @Test
    void newGoogleUserGetsAWorkspaceAndReturnsToTheSameAccount() throws Exception {
        String subject = UUID.randomUUID().toString(), email = newEmail();
        var first = new MockHttpSession();
        assertEquals("/", google(first, subject, email, true));
        var me = ok(first, "GET", "/api/me", null);
        assertEquals(email, me.get("email").asText());
        assertEquals("Gina Google", me.get("name").asText());
        assertEquals("OWNER", me.get("role").asText());
        assertEquals(4, ok(first, "GET", "/api/boards/" + firstBoard(first) + "/columns", null).size());

        // Google's id identifies the account even if the Google email changes.
        var second = new MockHttpSession();
        assertEquals("/", google(second, subject, newEmail(), true));
        assertEquals(me.get("id"), ok(second, "GET", "/api/me", null).get("id"));
    }

    @Test
    void existingAccountIsConnectedOnlyAfterItsPasswordIsEntered() throws Exception {
        String subject = UUID.randomUUID().toString(), email = register();
        var session = new MockHttpSession();
        assertEquals("/login?google_link", google(session, subject, email, true));
        assertEquals(401, meStatus(session));
        assertNull(users.findByEmailIgnoreCase(email).orElseThrow().getGoogleSubject());

        mvc.perform(post("/login").session(session).with(csrf()).param("username", email).param("password", PASSWORD));
        assertEquals(200, meStatus(session));

        var later = new MockHttpSession();
        assertEquals("/", google(later, subject, email, true));
        assertEquals(email, ok(later, "GET", "/api/me", null).get("email").asText());
        assertEquals(200, meStatus(signIn(email, PASSWORD)));
    }

    @Test
    void signingInToADifferentAccountDoesNotConnectGoogle() throws Exception {
        String email = register(), other = register();
        var session = new MockHttpSession();
        google(session, UUID.randomUUID().toString(), email, true);
        mvc.perform(post("/login").session(session).with(csrf()).param("username", other).param("password", PASSWORD));
        assertNull(users.findByEmailIgnoreCase(other).orElseThrow().getGoogleSubject());
        assertNull(users.findByEmailIgnoreCase(email).orElseThrow().getGoogleSubject());
    }

    @Test
    void signedInUserConnectsAndDisconnectsGoogle() throws Exception {
        String subject = UUID.randomUUID().toString(), email = register();
        var session = signIn(email, PASSWORD);
        assertEquals("/?google=mismatch", google(session, UUID.randomUUID().toString(), newEmail(), true));
        assertEquals(email, ok(session, "GET", "/api/me", null).get("email").asText());
        assertEquals("/?google=connected", google(session, subject, email, true));
        assertTrue(ok(session, "GET", "/api/me", null).get("googleConnected").asBoolean());
        ok(session, "DELETE", "/api/me/google", null);
        assertEquals("/login?google_link", google(new MockHttpSession(), subject, email, true));
    }

    @Test
    void googleSignInStillAsksForTheTwoFactorCode() throws Exception {
        String subject = UUID.randomUUID().toString(), email = newEmail();
        var first = new MockHttpSession();
        google(first, subject, email, true);
        String secret = ok(first, "POST", "/api/me/two-factor/setup", Map.of()).get("secret").asText();
        ok(first, "POST", "/api/me/two-factor/enable", Map.of("code", Totp.code(secret, Totp.currentStep() - 1)));

        var second = new MockHttpSession();
        assertEquals("/login/verify", google(second, subject, email, true));
        assertEquals(401, meStatus(second));
        mvc.perform(post("/login/verify").session(second).with(csrf()).param("code", Totp.code(secret, Totp.currentStep())));
        assertEquals(200, meStatus(second));
    }

    @Test
    void googleOnACompanyScreenNeverCreatesACompanyAndChecksTheRole() throws Exception {
        String subject = UUID.randomUUID().toString(), email = newEmail();
        var stranger = new MockHttpSession();
        mvc.perform(get("/login?as=admin&nocode").session(stranger));
        assertEquals("/login?google_unknown&as=admin&nocode", google(stranger, subject, email, true));
        assertFalse(users.existsByEmailIgnoreCase(email));

        google(new MockHttpSession(), subject, email, true);
        var wrong = new MockHttpSession();
        mvc.perform(get("/login?as=owner").session(wrong));
        assertEquals("/login?refused&as=owner", google(wrong, subject, email, true));
        assertEquals(401, meStatus(wrong));
        var right = new MockHttpSession();
        mvc.perform(get("/login?as=admin&nocode").session(right));
        assertEquals("/", google(right, subject, email, true));
        assertEquals(200, meStatus(right));
    }

    @Test
    void unverifiedGoogleEmailIsRejected() throws Exception {
        String email = newEmail();
        var session = new MockHttpSession();
        assertEquals("/login?google_error", google(session, UUID.randomUUID().toString(), email, false));
        assertEquals(401, meStatus(session));
        assertFalse(users.existsByEmailIgnoreCase(email));
    }

    @Test
    void disablingAGoogleAccountEndsItsSessionAndBlocksSignIn() throws Exception {
        String subject = UUID.randomUUID().toString(), email = newEmail();
        var session = new MockHttpSession();
        google(session, subject, email, true);
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.setEnabled(false);
        users.save(user);
        assertEquals(401, meStatus(session));
        assertEquals("/login?google_error", google(new MockHttpSession(), subject, email, true));
    }

    @Test
    void googleOnlyAccountHasNoUsablePassword() throws Exception {
        String email = newEmail();
        var session = new MockHttpSession();
        google(session, UUID.randomUUID().toString(), email, true);
        assertEquals("/login?error", mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "!"))
                .andReturn().getResponse().getRedirectedUrl());
        assertEquals(400, call(session, "POST", "/api/me/password",
                Map.of("currentPassword", "!", "newPassword", "A-new-password-1")).getStatus());
    }

    @Test
    void bothPagesOfferGoogle() throws Exception {
        for (String page : new String[]{"/login", "/register"}) {
            mvc.perform(get(page)).andExpect(content().string(containsString("/oauth2/authorization/google")));
        }
    }
}
