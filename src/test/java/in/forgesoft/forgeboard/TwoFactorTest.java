package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import in.forgesoft.forgeboard.service.Totp;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class TwoFactorTest extends ApiTestBase {
    private record Setup(String email, String secret, JsonNode recoveryCodes, MockHttpSession session) {}

    /** Registers an account and turns two-factor on with the previous step's code, leaving the current one unused. */
    private Setup withTwoFactor() throws Exception {
        String email = register();
        var session = signIn(email, PASSWORD);
        String secret = ok(session, "POST", "/api/me/two-factor/setup", Map.of("password", PASSWORD)).get("secret").asText();
        var codes = ok(session, "POST", "/api/me/two-factor/enable", Map.of("code", Totp.code(secret, Totp.currentStep() - 1)));
        return new Setup(email, secret, codes.get("recoveryCodes"), session);
    }

    private MockHttpServletResponse verify(MockHttpSession session, String code) throws Exception {
        return mvc.perform(post("/login/verify").session(session).with(csrf()).param("code", code)).andReturn().getResponse();
    }

    private int meStatus(MockHttpSession session) throws Exception {
        return call(session, "GET", "/api/me", null).getStatus();
    }

    private static String now(Setup setup) {
        return Totp.code(setup.secret(), Totp.currentStep());
    }

    @Test
    void codesMatchTheRfcTestVectors() {
        String secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"; // "12345678901234567890"
        assertEquals("287082", Totp.code(secret, 59 / 30));
        assertEquals("081804", Totp.code(secret, 1111111109L / 30));
        assertEquals("353130", Totp.code(secret, 20000000000L / 30));
    }

    @Test
    void passwordAloneDoesNotOpenTheAccount() throws Exception {
        Setup setup = withTwoFactor();
        var session = new MockHttpSession();
        var response = mvc.perform(post("/login").session(session).with(csrf()).param("username", setup.email()).param("password", PASSWORD))
                .andReturn().getResponse();
        assertEquals("/login/verify", response.getRedirectedUrl());
        assertEquals(401, meStatus(session));
        assertEquals(200, verify(session, "000000").getStatus());
        assertEquals(401, meStatus(session));

        assertEquals("/", verify(session, now(setup)).getRedirectedUrl());
        assertEquals(200, meStatus(session));
    }

    @Test
    void aCodeWorksOnlyOnce() throws Exception {
        Setup setup = withTwoFactor();
        String code = now(setup);
        assertEquals("/", verify(signIn(setup.email(), PASSWORD), code).getRedirectedUrl());
        var second = signIn(setup.email(), PASSWORD);
        verify(second, code);
        assertEquals(401, meStatus(second));
    }

    @Test
    void aRecoveryCodeWorksOnlyOnce() throws Exception {
        Setup setup = withTwoFactor();
        String code = setup.recoveryCodes().get(0).asText().toLowerCase().replace("-", " ");
        var first = signIn(setup.email(), PASSWORD);
        verify(first, code);
        assertEquals(9, ok(first, "GET", "/api/me", null).get("recoveryCodesLeft").asInt());
        var second = signIn(setup.email(), PASSWORD);
        verify(second, code);
        assertEquals(401, meStatus(second));
    }

    @Test
    void guessingIsStoppedAcrossSessions() throws Exception {
        Setup setup = withTwoFactor();
        for (int i = 0; i < 5; i++) assertEquals(200, verify(signIn(setup.email(), PASSWORD), "not-a-code").getStatus());
        var session = signIn(setup.email(), PASSWORD);
        assertEquals(429, verify(session, now(setup)).getStatus());
        assertEquals(401, meStatus(session));
    }

    @Test
    void turningItOnEndsOtherSessionsAndTurningItOffNeedsPasswordAndCode() throws Exception {
        String email = register();
        var other = signIn(email, PASSWORD);
        var session = signIn(email, PASSWORD);
        assertEquals(400, call(session, "POST", "/api/me/two-factor/setup", Map.of("password", "wrong")).getStatus());
        String secret = ok(session, "POST", "/api/me/two-factor/setup", Map.of("password", PASSWORD)).get("secret").asText();
        assertEquals(400, call(session, "POST", "/api/me/two-factor/enable", Map.of("code", "12")).getStatus());
        ok(session, "POST", "/api/me/two-factor/enable", Map.of("code", Totp.code(secret, Totp.currentStep() - 1)));
        assertEquals(401, meStatus(other));
        assertEquals(200, meStatus(session));

        String code = Totp.code(secret, Totp.currentStep());
        assertEquals(400, call(session, "POST", "/api/me/two-factor/disable", Map.of("password", "wrong", "code", code)).getStatus());
        assertEquals(400, call(session, "POST", "/api/me/two-factor/disable", Map.of("password", PASSWORD, "code", "111")).getStatus());
        ok(session, "POST", "/api/me/two-factor/disable", Map.of("password", PASSWORD, "code", code));
        assertEquals(200, meStatus(session));
        assertEquals(200, meStatus(signIn(email, PASSWORD)));
    }

    @Test
    void theCodePageNeedsAPassedFirstStep() throws Exception {
        assertEquals("/login", mvc.perform(get("/login/verify")).andReturn().getResponse().getRedirectedUrl());
        assertEquals("/login?expired", verify(new MockHttpSession(), "123456").getRedirectedUrl());
    }

    @Test
    void aTaskLinkSurvivesSigningIn() throws Exception {
        String email = register();
        var session = (MockHttpSession) mvc.perform(get("/?task=42")).andReturn().getRequest().getSession();
        assertEquals("/?task=42", mvc.perform(post("/login").session(session).with(csrf()).param("username", email).param("password", PASSWORD))
                .andReturn().getResponse().getRedirectedUrl());
    }
}
