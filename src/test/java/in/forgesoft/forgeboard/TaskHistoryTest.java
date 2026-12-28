package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TaskHistoryTest extends ApiTestBase {
    private MockHttpSession session;
    private long board, todo, done;

    @BeforeEach
    void signInToANewWorkspace() throws Exception {
        session = signIn(register(), PASSWORD);
        board = firstBoard(session);
        todo = column(session, board, 0);
        done = column(session, board, 3);
    }

    private JsonNode history(long task) throws Exception {
        return ok(session, "GET", "/api/tasks/" + task + "/history", null);
    }

    private void move(long task, long column) throws Exception {
        ok(session, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", column, "position", 0));
    }

    private List<String> download(String path) throws Exception {
        var response = call(session, "GET", path, null);
        assertEquals(200, response.getStatus());
        assertTrue(response.getHeader("Content-Disposition").contains(".csv"));
        return response.getContentAsString(StandardCharsets.UTF_8).lines().toList();
    }

    @Test
    void recordsOldAndNewValuesAndSkipsSavesThatChangeNothing() throws Exception {
        long task = createTask(session, board, Map.of("title", "First", "columnId", todo));
        ok(session, "PATCH", "/api/tasks/" + task, Map.of("title", "Second", "priority", "HIGH"));
        ok(session, "PATCH", "/api/tasks/" + task, Map.of("title", "Second", "priority", "HIGH"));

        JsonNode events = history(task).get("events");
        assertEquals(2, events.size());
        JsonNode changes = events.get(1).get("changes");
        assertEquals(2, changes.size());
        assertEquals("Title", changes.get(0).get("field").asText());
        assertEquals("First", changes.get(0).get("oldValue").asText());
        assertEquals("Second", changes.get(0).get("newValue").asText());
        assertEquals("Priority", changes.get(1).get("field").asText());
    }

    @Test
    void tracksStagesCompletionAndReopening() throws Exception {
        long task = createTask(session, board, Map.of("title", "Ship it", "columnId", todo));
        assertTrue(history(task).get("completedAt").isNull());
        move(task, done);
        move(task, done); // reordering inside a group is not a new stage

        JsonNode finished = history(task);
        assertFalse(finished.get("completedAt").isNull());
        assertTrue(finished.get("stagesComplete").asBoolean());
        List<String> groups = new ArrayList<>();
        finished.get("stages").forEach(s -> groups.add(s.get("group").asText()));
        assertEquals(List.of("To do", "Done"), groups);
        assertFalse(finished.get("stages").get(0).get("leftAt").isNull());
        assertTrue(finished.get("stages").get(1).get("leftAt").isNull());

        ok(session, "PATCH", "/api/tasks/" + task, Map.of("columnId", todo));
        JsonNode reopened = history(task);
        assertTrue(reopened.get("completedAt").isNull());
        assertEquals(3, reopened.get("stages").size());
    }

    @Test
    void historySurvivesDeletionButStaysInsideItsWorkspace() throws Exception {
        long task = createTask(session, board, Map.of("title", "Short lived", "columnId", todo));
        var stranger = signIn(register(), PASSWORD);
        assertEquals(404, call(stranger, "GET", "/api/tasks/" + task + "/history", null).getStatus());

        ok(session, "DELETE", "/api/tasks/" + task, null);
        JsonNode deleted = history(task);
        assertTrue(deleted.get("deleted").asBoolean());
        assertEquals("Short lived", deleted.get("title").asText());
        assertFalse(deleted.get("stages").get(0).get("leftAt").isNull());
        for (String path : List.of("/history", "/history/export")) {
            assertEquals(404, call(stranger, "GET", "/api/tasks/" + task + path, null).getStatus());
        }
        assertEquals(404, call(stranger, "GET", "/api/history/export?by=task&boardId=" + board, null).getStatus());
        assertFalse(call(stranger, "GET", "/api/history/export?by=task", null).getContentAsString().contains("Short lived"));
    }

    @Test
    void taskWiseLogsKeepEachTasksEventsTogether() throws Exception {
        long a = createTask(session, board, Map.of("title", "Task A", "columnId", todo));
        long b = createTask(session, board, Map.of("title", "Task B", "columnId", todo));
        move(a, done);

        List<String> rows = download("/api/history/export?by=task&boardId=" + board);
        assertTrue(rows.get(0).startsWith("\uFEFF\"Board\",\"Task ID\""), rows.get(0));
        List<String> order = rows.stream().skip(1).map(r -> r.contains("\"Task A\"") ? "A" : "B").distinct().toList();
        assertEquals(List.of("A", "B"), order);
        int lastA = rows.stream().filter(r -> r.contains("\"Task A\"")).mapToInt(rows::indexOf).max().orElseThrow();
        assertTrue(rows.get(lastA).contains("TASK_MOVED"));
        assertTrue(lastA < rows.stream().filter(r -> r.contains("\"Task B\"")).mapToInt(rows::indexOf).min().orElseThrow());

        assertTrue(download("/api/tasks/" + b + "/history/export").stream().noneMatch(r -> r.contains("Task A")));
    }

    @Test
    void columnWiseLogsShowAMoveInBothColumns() throws Exception {
        long task = createTask(session, board, Map.of("title", "Traveller", "columnId", todo));
        move(task, done);

        List<String> moves = download("/api/history/export?by=column&boardId=" + board).stream()
                .filter(r -> r.contains("TASK_MOVED")).toList();
        assertEquals(2, moves.size());
        assertTrue(moves.get(0).contains("\"To do\"") && moves.get(0).contains("\"Left\""), moves.get(0));
        assertTrue(moves.get(1).contains("\"Done\"") && moves.get(1).contains("\"Entered\""), moves.get(1));
    }

    @Test
    void exportedTextCannotRunAsASpreadsheetFormula() throws Exception {
        long task = createTask(session, board, Map.of("title", "=HYPERLINK(\"http://evil\")", "columnId", todo));
        String csv = String.join("\n", download("/api/tasks/" + task + "/history/export"));
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"http://evil\"\")\""), csv);
        assertFalse(csv.contains("\"=HYPERLINK"));
    }

    @Test
    void unknownExportTypeIsRejected() throws Exception {
        assertEquals(400, call(session, "GET", "/api/history/export?by=nonsense", null).getStatus());
    }

    @Test
    void activityCanBeFilteredByBoard() throws Exception {
        var owner = signIn(register(), PASSWORD);
        long first = firstBoard(owner);
        long second = ok(owner, "POST", "/api/boards", Map.of("name", "Second")).get("id").asLong();
        createTask(owner, first, Map.of("title", "On first"));
        createTask(owner, second, Map.of("title", "On second"));
        for (long id : new long[]{first, second}) {
            var events = ok(owner, "GET", "/api/history?boardId=" + id, null);
            assertFalse(events.isEmpty());
            events.forEach(e -> assertEquals(id, e.get("boardId").asLong()));
        }
        var outsider = signIn(register(), PASSWORD);
        assertEquals(404, call(outsider, "GET", "/api/history?boardId=" + first, null).getStatus());
    }
}
