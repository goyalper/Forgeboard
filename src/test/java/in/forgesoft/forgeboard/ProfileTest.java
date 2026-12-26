package in.forgesoft.forgeboard;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProfileTest extends ApiTestBase {
    @Test
    void detailsAreSavedAndOtherFieldsKept() throws Exception {
        var session = signIn(register(), PASSWORD);
        ok(session, "PATCH", "/api/me", Map.of("jobTitle", "Designer", "bio", "Hello", "avatarColor", "#0d6b5f"));
        var me = ok(session, "PATCH", "/api/me", Map.of("phone", "+91 98765 43210"));
        assertEquals("Designer", me.get("jobTitle").asText());
        assertEquals("+91 98765 43210", me.get("phone").asText());
        assertEquals("Test User", me.get("name").asText());
        assertEquals(400, call(session, "PATCH", "/api/me", Map.of("avatarColor", "red;x:y")).getStatus());
        assertEquals(400, call(session, "PATCH", "/api/me", Map.of("name", "A")).getStatus());
        assertEquals(400, call(session, "PATCH", "/api/me", Map.of("bio", "x".repeat(501))).getStatus());
    }

    @Test
    void renamingKeepsYourTasksYours() throws Exception {
        var session = signIn(register(), PASSWORD);
        long task = createTask(session, firstBoard(session), Map.of("title", "Mine", "assignee", "Test User"));
        ok(session, "PATCH", "/api/me", Map.of("name", "New Name"));
        assertEquals("New Name", ok(session, "GET", "/api/tasks/" + task, null).get("assignee").asText());
    }

    @Test
    void searchFindsOnlyThisWorkspacesTasks() throws Exception {
        var mine = signIn(register(), PASSWORD);
        var theirs = signIn(register(), PASSWORD);
        createTask(mine, firstBoard(mine), Map.of("title", "Findable needle"));
        assertEquals(1, ok(mine, "GET", "/api/search?q=NEEDLE", null).size());
        assertEquals(0, ok(theirs, "GET", "/api/search?q=needle", null).size());
    }
}
