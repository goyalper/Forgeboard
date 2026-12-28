package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import in.forgesoft.forgeboard.repo.TaskRepository;
import in.forgesoft.forgeboard.service.TaskAccess;
import in.forgesoft.forgeboard.service.TaskTrash;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** One company, two departments: Mina manages Evan and Eli, Noor manages Zoya. */
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RoleAccessTest extends ApiTestBase {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13, 'I', 'H'};

    @Autowired JdbcTemplate sql;
    @Autowired TaskAccess access;
    @Autowired TaskTrash trash;
    @Autowired TaskRepository tasks;

    private MockHttpSession admin, mina, noor, evan, eli, zoya;
    private long minaId, noorId, evanId, eliId, zoyaId, board;

    private record Person(long id, MockHttpSession session) {}

    private Person add(MockHttpSession by, String name, String role, Long manager) throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "email", email, "password", PASSWORD, "role", role));
        if (manager != null) body.put("managerId", manager);
        long id = ok(by, "POST", "/api/members", body).get("id").asLong();
        return new Person(id, signIn(email, PASSWORD));
    }

    @BeforeEach
    void company() throws Exception {
        admin = signIn(register(), PASSWORD);
        Person p = add(admin, "Mina Manager", "MANAGER", null); mina = p.session(); minaId = p.id();
        p = add(admin, "Noor Manager", "MANAGER", null); noor = p.session(); noorId = p.id();
        p = add(admin, "Evan Employee", "MEMBER", minaId); evan = p.session(); evanId = p.id();
        p = add(mina, "Eli Employee", "MEMBER", null); eli = p.session(); eliId = p.id();
        p = add(admin, "Zoya Employee", "MEMBER", noorId); zoya = p.session(); zoyaId = p.id();
        board = firstBoard(admin);
    }

    private long task(MockHttpSession by, String title, Long... people) throws Exception {
        return createTask(by, board, Map.of("title", title, "assigneeIds", List.of(people), "dueDate", LocalDate.now().toString()));
    }

    private int status(MockHttpSession session, String method, String path, Object body) throws Exception {
        return call(session, method, path, body).getStatus();
    }

    private JsonNode person(MockHttpSession as, long id) throws Exception {
        for (JsonNode m : ok(as, "GET", "/api/members", null)) if (m.get("id").asLong() == id) return m;
        return fail("not listed");
    }

    /** Every place that lists tasks must agree with opening the task directly. */
    private void assertSees(boolean sees, MockHttpSession session, long task, String title) throws Exception {
        for (String path : List.of("/api/boards/" + board + "/tasks", "/api/search?q=" + title, "/api/due", "/api/calendar", "/api/history",
                "/api/history?boardId=" + board, "/api/history/export?by=task", "/api/history/export?by=column", "/api/notifications")) {
            boolean found = call(session, "GET", path, null).getContentAsString(StandardCharsets.UTF_8).contains(title);
            if (!sees) assertFalse(found, path);
            else if (!path.endsWith("notifications")) assertTrue(found, path);
        }
        for (String part : List.of("", "/comments", "/checklist", "/attachments", "/history", "/history/export", "/locks")) {
            assertEquals(sees ? 200 : 404, status(session, "GET", "/api/tasks/" + task + part, null), part);
        }
        if (!sees) {
            assertEquals(404, status(session, "POST", "/api/tasks/" + task + "/comments", Map.of("message", "Hi")));
            assertEquals(404, status(session, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", column(admin, board, 1))));
        }
    }

    @Test
    void tasksAreSeenOnlyByTheirPeople() throws Exception {
        long evans = task(admin, "Evanstask", evanId);
        assertSees(true, evan, evans, "Evanstask");
        assertSees(true, mina, evans, "Evanstask");
        assertSees(true, admin, evans, "Evanstask");
        assertSees(false, eli, evans, "Evanstask");
        assertSees(false, zoya, evans, "Evanstask");
        assertSees(false, noor, evans, "Evanstask");
        assertEquals(0, ok(zoya, "GET", "/api/analytics", null).get("tasks").asInt());

        long general = task(admin, "Generaltask");
        for (var session : List.of(evan, eli, zoya, mina, noor)) assertSees(true, session, general, "Generaltask");
    }

    @Test
    void severalPeopleShareATaskAcrossDepartments() throws Exception {
        long shared = task(admin, "Sharedtask", evanId, zoyaId);
        for (var session : List.of(evan, zoya, mina, noor)) assertSees(true, session, shared, "Sharedtask");
        assertSees(false, eli, shared, "Sharedtask");
        assertEquals("Evan Employee, Zoya Employee", ok(evan, "GET", "/api/tasks/" + shared, null).get("assignee").asText());
        assertEquals(1, ok(zoya, "GET", "/api/dashboard", null).get("summary").get("tasks").asInt());
        ok(evan, "POST", "/api/tasks/" + shared + "/checklist", Map.of("text", "My part"));
        ok(zoya, "POST", "/api/tasks/" + shared + "/comments", Map.of("message", "Mine is done"));

        // A manager changes their own people only; the other department's stay.
        assertEquals(403, status(mina, "PATCH", "/api/tasks/" + shared, Map.of("assigneeIds", List.of(evanId))));
        ok(mina, "PATCH", "/api/tasks/" + shared, Map.of("assigneeIds", List.of(eliId, zoyaId)));
        assertSees(false, evan, shared, "Sharedtask");
        assertSees(true, eli, shared, "Sharedtask");
    }

    @Test
    void employeesDoTheWorkButManagersSetIt() throws Exception {
        long task = task(mina, "Work", evanId);
        assertEquals(403, status(evan, "POST", "/api/boards/" + board + "/tasks", Map.of("title", "Mine")));
        assertEquals(403, status(evan, "PATCH", "/api/tasks/" + task, Map.of("title", "Easier")));
        assertEquals(403, status(evan, "PATCH", "/api/tasks/" + task, Map.of("assigneeIds", List.of())));
        assertEquals(403, status(evan, "DELETE", "/api/tasks/" + task, null));
        ok(evan, "PATCH", "/api/tasks/" + task, Map.of("columnId", column(admin, board, 1)));
        ok(evan, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", column(admin, board, 2)));

        assertEquals(403, status(mina, "POST", "/api/boards/" + board + "/tasks", Map.of("title", "X", "assigneeIds", List.of(zoyaId))));
        assertEquals(400, status(admin, "POST", "/api/boards/" + board + "/tasks", Map.of("title", "X", "assigneeIds", List.of(999999))));
    }

    @Test
    void takingANameGivesNoAccess() throws Exception {
        long evans = task(admin, "Evanstask", evanId);
        ok(zoya, "PATCH", "/api/me", Map.of("name", "Evan Employee"));
        assertSees(false, zoya, evans, "Evanstask");
        ok(evan, "PATCH", "/api/me", Map.of("name", "Evan Renamed"));
        assertEquals("Evan Renamed", ok(evan, "GET", "/api/tasks/" + evans, null).get("assignee").asText());
    }

    @Test
    void managersManageOnlyTheirDepartment() throws Exception {
        ok(mina, "PATCH", "/api/members/" + evanId, Map.of("name", "Evan Senior", "jobTitle", "Lead", "phone", "123"));
        assertEquals("Lead", person(admin, evanId).get("jobTitle").asText());
        assertEquals("Mina Manager’s team", person(zoya, evanId).get("department").asText());
        assertFalse(person(noor, evanId).has("phone"));
        for (long other : new long[]{zoyaId, noorId, minaId}) {
            assertEquals(403, status(mina, "PATCH", "/api/members/" + other, Map.of("name", "Changed")));
        }
        assertEquals(403, status(mina, "DELETE", "/api/members/" + zoyaId, null));
        assertEquals(403, status(mina, "PATCH", "/api/members/" + evanId, Map.of("role", "ADMIN")));
        assertEquals(403, status(mina, "PATCH", "/api/members/" + evanId, Map.of("managerId", noorId)));
        assertEquals(403, status(mina, "POST", "/api/members", Map.of("name", "Boss", "email", "b@example.com", "password", PASSWORD, "role", "MANAGER")));
        for (long other : new long[]{eliId, evanId}) assertEquals(403, status(evan, "PATCH", "/api/members/" + other, Map.of("jobTitle", "CEO")));
        assertEquals(403, status(evan, "POST", "/api/members", Map.of("name", "Pal", "email", "p@example.com", "password", PASSWORD)));

        ok(admin, "PATCH", "/api/members/" + minaId, Map.of("department", "Sales"));
        assertEquals("Sales", person(evan, evanId).get("department").asText());
        ok(admin, "PATCH", "/api/members/" + evanId, Map.of("managerId", noorId));
        assertEquals(403, status(mina, "PATCH", "/api/members/" + evanId, Map.of("jobTitle", "Back")));
        ok(noor, "PATCH", "/api/members/" + evanId, Map.of("jobTitle", "Moved"));
    }

    @Test
    void groupsAreForManagersAndTheEmployeesTheyChoose() throws Exception {
        String path = "/api/boards/" + board + "/columns";
        assertEquals(403, status(evan, "POST", path, Map.of("name", "Mine")));
        assertEquals(403, status(noor, "PATCH", "/api/members/" + evanId, Map.of("manageGroups", true)));
        ok(mina, "PATCH", "/api/members/" + evanId, Map.of("manageGroups", true));
        assertTrue(ok(evan, "GET", "/api/me", null).get("canManageGroups").asBoolean());
        long group = ok(evan, "POST", path, Map.of("name", "Mine")).get("id").asLong();
        assertEquals(403, status(evan, "POST", "/api/boards", Map.of("name", "Board")));
        assertEquals(403, status(evan, "DELETE", "/api/boards/" + board, null));
        assertEquals(403, status(evan, "PATCH", "/api/members/" + eliId, Map.of("manageGroups", true)));
        ok(noor, "PATCH", "/api/columns/" + group, Map.of("name", "Noor's"));
        // Moving to another manager takes the right away.
        ok(admin, "PATCH", "/api/members/" + evanId, Map.of("managerId", noorId));
        assertEquals(403, status(evan, "DELETE", "/api/columns/" + group, null));
    }

    @Test
    void aBoardWithHiddenTasksCannotBeDeletedByAManager() throws Exception {
        task(admin, "Zoyastask", zoyaId);
        assertEquals(409, status(mina, "DELETE", "/api/boards/" + board, null));
        ok(admin, "DELETE", "/api/boards/" + board, null);
    }

    @Test
    void droppingBetweenVisibleTasksWorksAroundHiddenOnes() throws Exception {
        long first = task(admin, "First", evanId);
        task(admin, "Hidden", zoyaId);
        long second = task(admin, "Second", evanId), third = task(admin, "Third", evanId);
        ok(evan, "POST", "/api/tasks/" + third + "/move", Map.of("columnId", column(admin, board, 0), "position", 1));
        List<Long> order = new ArrayList<>();
        ok(evan, "GET", "/api/boards/" + board + "/tasks", null).forEach(t -> order.add(t.get("id").asLong()));
        order.retainAll(List.of(first, second, third));
        assertEquals(List.of(first, third, second), order);
    }

    @Test
    void removedPeoplesTasksGoToTheirManagerAndStayPrivate() throws Exception {
        long evans = task(admin, "Evanstask", evanId), shared = task(admin, "Sharedtask", evanId, eliId);
        ok(mina, "DELETE", "/api/members/" + evanId, null);
        assertEquals("Mina Manager", ok(mina, "GET", "/api/tasks/" + evans, null).get("assignee").asText());
        assertEquals("Eli Employee", ok(eli, "GET", "/api/tasks/" + shared, null).get("assignee").asText());
        assertSees(false, zoya, evans, "Evanstask");
        ok(admin, "PATCH", "/api/members/" + minaId, Map.of("role", "MEMBER"));
        assertEquals("", person(admin, eliId).get("department").asText());
    }

    @Test
    void olderTasksWithOnlyANameAreLinkedToThatPerson() throws Exception {
        long evans = task(admin, "Evanstask", evanId), gone = task(admin, "Gonetask", evanId);
        sql.update("delete from task_assignees where task_id in (?, ?)", evans, gone);
        sql.update("update tasks set assignee = 'Someone Who Left' where id = ?", gone);
        access.linkNamedAssignees();
        assertSees(true, evan, evans, "Evanstask");
        assertSees(false, zoya, evans, "Evanstask");
        assertSees(false, evan, gone, "Gonetask");
        ok(admin, "GET", "/api/tasks/" + gone, null);
    }

    @Test
    void aDeletedTaskComesBackWithEverythingOnIt() throws Exception {
        long task = task(mina, "Precious", evanId);
        ok(evan, "POST", "/api/tasks/" + task + "/comments", Map.of("message", "Keep me"));
        ok(evan, "POST", "/api/tasks/" + task + "/checklist", Map.of("text", "Step"));
        ok(mina, "DELETE", "/api/tasks/" + task, null);
        for (var session : List.of(admin, mina, evan)) assertEquals(404, status(session, "GET", "/api/tasks/" + task, null));
        assertFalse(call(evan, "GET", "/api/history", null).getContentAsString().contains("Precious"));
        assertFalse(call(noor, "GET", "/api/history", null).getContentAsString().contains("Precious"));
        assertEquals(403, status(evan, "POST", "/api/tasks/" + task + "/restore", Map.of()));
        assertEquals(404, status(noor, "POST", "/api/tasks/" + task + "/restore", Map.of()));
        assertEquals(404, status(signIn(register(), PASSWORD), "POST", "/api/tasks/" + task + "/restore", Map.of()));

        ok(mina, "POST", "/api/tasks/" + task + "/restore", Map.of());
        assertSees(true, evan, task, "Precious");
        assertEquals(1, ok(evan, "GET", "/api/tasks/" + task + "/comments", null).size());
        assertEquals(1, ok(evan, "GET", "/api/tasks/" + task + "/checklist", null).size());
        assertEquals(404, status(mina, "POST", "/api/tasks/" + task + "/restore", Map.of()));
    }

    @Test
    void deletedTasksAreErasedAfterAWeekOrWithTheirBoard() throws Exception {
        long old = task(admin, "Old", evanId), recent = task(admin, "Recent", evanId);
        ok(evan, "POST", "/api/tasks/" + old + "/comments", Map.of("message", "Bye"));
        for (long id : new long[]{old, recent}) ok(admin, "DELETE", "/api/tasks/" + id, null);
        sql.update("update tasks set deleted_at = ? where id = ?", java.sql.Timestamp.from(Instant.now().minus(8, ChronoUnit.DAYS)), old);
        trash.empty();
        assertEquals(404, status(admin, "POST", "/api/tasks/" + old + "/restore", Map.of()));
        assertEquals(0, sql.queryForObject("select count(*) from task_comments where task_id = ?", Integer.class, old));
        ok(admin, "POST", "/api/tasks/" + recent + "/restore", Map.of());
        ok(admin, "DELETE", "/api/tasks/" + recent, null);
        ok(admin, "DELETE", "/api/boards/" + board, null);
        assertEquals(0, sql.queryForObject("select count(*) from tasks where board_id = ?", Integer.class, board));
    }

    @Test
    void onlyTechAdminsReadAndChangeTheCompanyProfile() throws Exception {
        Map<String, Object> profile = new HashMap<>(Map.of("name", "Acme Tools", "address", "1 Main Road\nPune", "phone", "020 1234",
                "email", "hello@acme.example", "website", "www.acme.example", "gstin", "27abcde1234f1z5"));
        for (var session : List.of(mina, evan)) {
            assertEquals(403, status(session, "GET", "/api/company", null));
            assertEquals(403, status(session, "PUT", "/api/company", profile));
        }
        String code = ok(admin, "GET", "/api/company", null).get("code").asText();
        ok(admin, "PUT", "/api/company", profile);
        JsonNode saved = ok(admin, "GET", "/api/company", null);
        assertEquals("https://www.acme.example", saved.get("website").asText());
        assertEquals("27ABCDE1234F1Z5", saved.get("gstin").asText());
        assertEquals("1 Main Road\nPune", saved.get("address").asText());
        assertEquals(code, saved.get("code").asText());
        assertEquals("Acme Tools", ok(evan, "GET", "/api/me", null).at("/workspace/name").asText());
        for (var wrong : Map.of("name", " ", "email", "nope", "website", "javascript://x", "gstin", "123", "phone", "1".repeat(41)).entrySet()) {
            Map<String, Object> bad = new HashMap<>(profile);
            bad.put(wrong.getKey(), wrong.getValue());
            assertEquals(400, status(admin, "PUT", "/api/company", bad), wrong.getKey());
        }
        ok(admin, "PUT", "/api/company", Map.of("name", "Acme Tools"));
        assertEquals("", ok(admin, "GET", "/api/company", null).get("gstin").asText());
    }

    private int upload(MockHttpSession session, String path, byte[] content) throws Exception {
        return mvc.perform(multipart(path).file(new MockMultipartFile("file", "x.png", "image/png", content)).session(session).with(csrf()))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void everyoneSetsTheirPhotoAndOnlyAdminsTheLogo() throws Exception {
        assertEquals(200, upload(evan, "/api/me/photo", PNG));
        String photo = person(zoya, evanId).get("photo").asText();
        assertEquals("image/png", call(zoya, "GET", photo, null).getContentType());
        assertEquals(404, status(signIn(register(), PASSWORD), "GET", photo, null));
        assertEquals(400, upload(evan, "/api/me/photo", "<svg onload=alert(1)></svg>".getBytes()));
        ok(evan, "DELETE", "/api/me/photo", null);
        assertEquals("", person(zoya, evanId).get("photo").asText());

        for (var session : List.of(mina, evan)) assertEquals(403, upload(session, "/api/company/logo", PNG));
        assertEquals(200, upload(admin, "/api/company/logo", PNG));
        String logo = ok(evan, "GET", "/api/me", null).at("/workspace/logo").asText();
        assertEquals(200, mvc.perform(get(logo)).andReturn().getResponse().getStatus());
        String code = ok(admin, "GET", "/api/dashboard", null).get("code").asText();
        assertTrue(mvc.perform(get("/login?as=manager&company=" + code)).andReturn().getResponse().getContentAsString().contains(logo.split("\\?")[0]));
        ok(admin, "DELETE", "/api/company/logo", null);
        assertEquals(404, mvc.perform(get(logo)).andReturn().getResponse().getStatus());
    }
}
