package in.forgesoft.forgeboard;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaskUpdateTest extends ApiTestBase {
    @Test
    void nullTextFieldsLeaveTheTaskUnchanged() throws Exception {
        var session = signIn(register(), PASSWORD);
        long task = createTask(session, firstBoard(session), Map.of("title", "Real title", "description", "Real description", "assignee", "Test User"));

        Map<String, Object> body = new HashMap<>();
        for (String field : new String[]{"title", "description", "assignee", "labels"}) body.put(field, null);
        body.put("priority", "HIGH");
        ok(session, "PATCH", "/api/tasks/" + task, body);

        var saved = ok(session, "GET", "/api/tasks/" + task, null);
        assertEquals("Real title", saved.get("title").asText());
        assertEquals("Real description", saved.get("description").asText());
        assertEquals("Test User", saved.get("assignee").asText());
        assertEquals("", saved.get("labels").asText());
        assertEquals("HIGH", saved.get("priority").asText());
    }

    @Test
    void aTaskCannotBeCreatedInAnotherWorkspacesColumn() throws Exception {
        var mine = signIn(register(), PASSWORD);
        var other = signIn(register(), PASSWORD);
        long foreignColumn = column(other, firstBoard(other), 0);
        assertEquals(400, call(mine, "POST", "/api/boards/" + firstBoard(mine) + "/tasks",
                Map.of("title", "Sneaky", "columnId", foreignColumn)).getStatus());
    }
}
