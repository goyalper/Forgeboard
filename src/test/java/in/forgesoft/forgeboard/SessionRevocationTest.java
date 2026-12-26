package in.forgesoft.forgeboard;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SessionRevocationTest extends ApiTestBase {
    @Test
    void disablingAnAccountEndsItsOpenSession() throws Exception {
        String email = register();
        var session = signIn(email, PASSWORD);
        assertEquals(200, call(session, "GET", "/api/me", null).getStatus());

        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.setEnabled(false);
        users.save(user);

        assertEquals(401, call(session, "POST", "/api/boards", Map.of("name", "Still here")).getStatus());
    }

    @Test
    void changingThePasswordSignsOutOtherSessionsOnly() throws Exception {
        String email = register();
        var current = signIn(email, PASSWORD);
        var other = signIn(email, PASSWORD);

        ok(current, "POST", "/api/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "A-new-password-1"));

        assertEquals(200, call(current, "GET", "/api/me", null).getStatus());
        assertEquals(401, call(other, "GET", "/api/me", null).getStatus());
        assertEquals(200, call(signIn(email, "A-new-password-1"), "GET", "/api/me", null).getStatus());
    }
}
