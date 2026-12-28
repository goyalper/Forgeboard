package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Default subtasks per group, and the order of groups. */
class ColumnFeaturesTest extends ApiTestBase {
    @Autowired WorkspaceRepository workspaces;

    private void setDefaults(MockHttpSession session, long column, String... defaults) throws Exception {
        ok(session, "PATCH", "/api/columns/" + column, Map.of("defaultSubtasks", List.of(defaults)));
    }

    private void move(MockHttpSession session, long task, long column) throws Exception {
        ok(session, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", column));
    }

    private JsonNode subtasks(MockHttpSession session, long task) throws Exception {
        return ok(session, "GET", "/api/tasks/" + task + "/checklist", null);
    }

    private List<String> texts(MockHttpSession session, long task) throws Exception {
        return subtasks(session, task).findValuesAsText("text");
    }

    private List<Long> order(MockHttpSession session, long board) throws Exception {
        List<Long> ids = new ArrayList<>();
        ok(session, "GET", "/api/boards/" + board + "/columns", null).forEach(c -> ids.add(c.get("id").asLong()));
        return ids;
    }

    private void suspend(MockHttpSession session) throws Exception {
        Workspace workspace = workspaces.findById(ok(session, "GET", "/api/me", null).at("/workspace/id").asLong()).orElseThrow();
        workspace.setSubscriptionStatus("SUSPENDED");
        workspaces.save(workspace);
    }

    @Test
    void defaultsAreSetWhenCreatingAGroupAndCleaned() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session);
        var column = ok(session, "POST", "/api/boards/" + board + "/columns",
                Map.of("name", "QA", "defaultSubtasks", List.of(" Test on phone ", "", "test on PHONE", "Write notes")));
        assertEquals("[\"Test on phone\",\"Write notes\"]", column.get("defaultSubtasks").toString());
        assertEquals(column.get("defaultSubtasks"), ok(session, "GET", "/api/boards/" + board + "/columns", null).get(4).get("defaultSubtasks"));

        ok(session, "PATCH", "/api/columns/" + column.get("id").asLong(), Map.of("name", "Testing"));
        assertEquals(column.get("defaultSubtasks"), ok(session, "GET", "/api/boards/" + board + "/columns", null).get(4).get("defaultSubtasks"));

        assertEquals(400, call(session, "POST", "/api/boards/" + board + "/columns",
                Map.of("name", "Long", "defaultSubtasks", List.of("x".repeat(256)))).getStatus());
    }

    @Test
    void draggingOrEditingATaskIntoAGroupAddsItsDefaults() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session), start = column(session, board, 0), review = column(session, board, 2);
        setDefaults(session, review, "Check copy", "Check links");

        long dragged = createTask(session, board, Map.of("title", "Dragged", "columnId", start));
        assertTrue(texts(session, dragged).isEmpty());
        move(session, dragged, review);
        assertEquals(List.of("Check copy", "Check links"), texts(session, dragged));

        long edited = createTask(session, board, Map.of("title", "Edited", "columnId", start));
        ok(session, "PATCH", "/api/tasks/" + edited, Map.of("columnId", review));
        assertEquals(List.of("Check copy", "Check links"), texts(session, edited));

        long created = createTask(session, board, Map.of("title", "Created here", "columnId", review));
        assertEquals(List.of("Check copy", "Check links"), texts(session, created));
    }

    @Test
    void stayingInTheSameGroupAddsNothing() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session), review = column(session, board, 2);
        long task = createTask(session, board, Map.of("title", "Already here", "columnId", review));
        setDefaults(session, review, "Check copy");

        ok(session, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", review, "position", 0));
        ok(session, "PATCH", "/api/tasks/" + task, Map.of("columnId", review, "title", "Renamed"));
        assertTrue(texts(session, task).isEmpty());
    }

    @Test
    void returningKeepsTheTasksOwnChangesAndAddsOnlyNewDefaults() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session), start = column(session, board, 0), review = column(session, board, 2);
        setDefaults(session, review, "Tick", "Rename", "Remove");
        long task = createTask(session, board, Map.of("title", "Back and forth", "columnId", start));
        move(session, task, review);
        var items = subtasks(session, task);
        ok(session, "PATCH", "/api/checklist/" + items.get(0).get("id").asLong(), Map.of("completed", true));
        ok(session, "PATCH", "/api/checklist/" + items.get(1).get("id").asLong(), Map.of("text", "Renamed"));
        ok(session, "DELETE", "/api/checklist/" + items.get(2).get("id").asLong(), null);
        assertEquals("[\"Tick\",\"Rename\",\"Remove\"]",
                ok(session, "GET", "/api/boards/" + board + "/columns", null).get(2).get("defaultSubtasks").toString());

        setDefaults(session, review, "Tick", "Rename", "Remove", "Brand new");
        move(session, task, start);
        move(session, task, review);
        assertEquals(List.of("Tick", "Renamed", "Brand new"), texts(session, task));
        var card = ok(session, "GET", "/api/boards/" + board + "/tasks", null).findParents("title").stream()
                .filter(t -> t.get("id").asLong() == task).findFirst().orElseThrow();
        assertEquals(3, card.get("subtaskCount").asInt());
        assertEquals(1, card.get("subtasksDone").asInt());
        assertTrue(subtasks(session, task).get(0).get("completed").asBoolean());
    }

    @Test
    void theSameDefaultInTwoGroupsIsRepeatedOnlyOnceTicked() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session), start = column(session, board, 0);
        for (int i = 1; i <= 2; i++) setDefaults(session, column(session, board, i), "Get sign-off");
        long open = createTask(session, board, Map.of("title", "Open", "columnId", start));
        long ticked = createTask(session, board, Map.of("title", "Ticked", "columnId", start));
        for (long task : new long[]{open, ticked}) move(session, task, column(session, board, 1));
        ok(session, "PATCH", "/api/checklist/" + subtasks(session, ticked).get(0).get("id").asLong(), Map.of("completed", true));
        for (long task : new long[]{open, ticked}) move(session, task, column(session, board, 2));
        assertEquals(1, texts(session, open).size());
        assertEquals(2, texts(session, ticked).size());
    }

    @Test
    void theNextRecurringTaskGetsTheDefaultsOfItsGroup() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session);
        setDefaults(session, column(session, board, 0), "Prepare");
        long task = createTask(session, board, Map.of("title", "Weekly", "dueDate", "2030-01-01", "recurrenceType", "WEEKLY"));
        move(session, task, column(session, board, 3));
        for (JsonNode t : ok(session, "GET", "/api/boards/" + board + "/tasks", null)) {
            if (!"2030-01-08".equals(t.get("dueDate").asText())) continue;
            assertEquals(List.of("Prepare"), texts(session, t.get("id").asLong()));
            return;
        }
        throw new AssertionError("no next occurrence");
    }

    @Test
    void groupsAreReorderedAndNewOnesGoLast() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session);
        List<Long> ids = order(session, board);
        List<Long> wanted = List.of(ids.get(3), ids.get(0), ids.get(2), ids.get(1));
        ok(session, "PUT", "/api/boards/" + board + "/columns/order", Map.of("columnIds", wanted));
        assertEquals(wanted, order(session, board));

        ok(session, "DELETE", "/api/columns/" + wanted.get(0), null);
        long added = ok(session, "POST", "/api/boards/" + board + "/columns", Map.of("name", "Last")).get("id").asLong();
        assertEquals(added, order(session, board).get(3));
    }

    @Test
    void anOrderThatDoesNotMatchTheBoardIsRejected() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session);
        List<Long> ids = order(session, board);
        String path = "/api/boards/" + board + "/columns/order";
        assertEquals(409, call(session, "PUT", path, Map.of("columnIds", ids.subList(0, 3))).getStatus());
        assertEquals(409, call(session, "PUT", path, Map.of("columnIds", List.of(ids.get(0), ids.get(0), ids.get(1), ids.get(2)))).getStatus());
        assertEquals(400, call(session, "PUT", path, Map.of()).getStatus());
        assertEquals(ids, order(session, board));
    }

    @Test
    void outsidersCannotReorderOrSetDefaults() throws Exception {
        var owner = signIn(register(), PASSWORD);
        var outsider = signIn(register(), PASSWORD);
        long board = firstBoard(owner);
        List<Long> ids = order(owner, board);
        List<Long> reversed = new ArrayList<>(ids);
        java.util.Collections.reverse(reversed);
        assertEquals(404, call(outsider, "PUT", "/api/boards/" + board + "/columns/order", Map.of("columnIds", reversed)).getStatus());
        assertEquals(404, call(outsider, "PATCH", "/api/columns/" + ids.get(0), Map.of("defaultSubtasks", List.of("Sneaky"))).getStatus());
        // Another workspace's groups cannot be pulled into one's own board either.
        assertEquals(409, call(outsider, "PUT", "/api/boards/" + firstBoard(outsider) + "/columns/order", Map.of("columnIds", ids)).getStatus());
        assertEquals(ids, order(owner, board));
        assertEquals("[]", ok(owner, "GET", "/api/boards/" + board + "/columns", null).get(0).get("defaultSubtasks").toString());
    }

    @Test
    void chosenEmployeesCanReorderButNobodyCanWithoutAccess() throws Exception {
        var owner = signIn(register(), PASSWORD);
        String email = "member-" + UUID.randomUUID() + "@example.com";
        ok(owner, "POST", "/api/members", Map.of("name", "Member", "email", email, "password", PASSWORD, "role", "MEMBER", "manageGroups", true));
        var member = signIn(email, PASSWORD);
        long board = firstBoard(owner);
        List<Long> reversed = new ArrayList<>(order(owner, board));
        java.util.Collections.reverse(reversed);
        String path = "/api/boards/" + board + "/columns/order";
        ok(member, "PUT", path, Map.of("columnIds", reversed));
        assertEquals(reversed, order(owner, board));

        suspend(owner);
        assertEquals(402, call(member, "PUT", path, Map.of("columnIds", reversed)).getStatus());
        assertEquals(402, call(member, "PATCH", "/api/columns/" + reversed.get(0), Map.of("defaultSubtasks", List.of("Late"))).getStatus());
    }

    @Test
    void theLastGroupMarksTasksDone() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = firstBoard(session), start = column(session, board, 0), review = column(session, board, 2);
        ok(session, "PATCH", "/api/columns/" + column(session, board, 3), Map.of("name", "Shipped"));
        long shipped = column(session, board, 3);
        long task = createTask(session, board, Map.of("title", "Late", "columnId", start, "dueDate", "2020-01-01", "recurrenceType", "YEARLY"));
        int before = ok(session, "GET", "/api/analytics", null).get("completed").asInt();
        int tasks = ok(session, "GET", "/api/boards/" + board + "/tasks", null).size();

        move(session, task, review);
        assertEquals(before, ok(session, "GET", "/api/analytics", null).get("completed").asInt());
        assertEquals(1, ok(session, "GET", "/api/analytics", null).get("overdue").asInt());

        move(session, task, shipped);
        var analytics = ok(session, "GET", "/api/analytics", null);
        assertEquals(before + 1, analytics.get("completed").asInt());
        assertEquals(tasks + 1, ok(session, "GET", "/api/boards/" + board + "/tasks", null).size(), "the next repeat is created");
        assertTrue(ok(session, "GET", "/api/due", null).findValues("id").stream().noneMatch(id -> id.asLong() == task));
        assertTrue(ok(session, "GET", "/api/tasks/" + task + "/history", null).get("completedAt").isTextual()
                || ok(session, "GET", "/api/tasks/" + task + "/history", null).get("completedAt").isNumber());
        var columns = ok(session, "GET", "/api/boards/" + board + "/columns", null);
        assertTrue(columns.get(3).get("finished").asBoolean());
        assertEquals(false, columns.get(2).get("finished").asBoolean());

        // The rule follows the order of the groups.
        List<Long> ids = order(session, board);
        ok(session, "PUT", "/api/boards/" + board + "/columns/order", Map.of("columnIds", List.of(shipped, ids.get(0), ids.get(1), review)));
        assertEquals(before, ok(session, "GET", "/api/analytics", null).get("completed").asInt());
    }

    @Test
    void theOnlyGroupOfABoardIsNotDone() throws Exception {
        var session = signIn(register(), PASSWORD);
        long board = ok(session, "POST", "/api/boards", Map.of("name", "Small")).get("id").asLong();
        List<Long> ids = order(session, board);
        for (long id : ids.subList(1, 4)) ok(session, "DELETE", "/api/columns/" + id, null);
        assertEquals(false, ok(session, "GET", "/api/boards/" + board + "/columns", null).get(0).get("finished").asBoolean());
    }
}
