package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.Totp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class LoginModeTest extends ApiTestBase {
    @Autowired WorkspaceRepository workspaces;
    @Autowired CompanyCodes codes;

    private String add(MockHttpSession admin, String name, String role) throws Exception {
        String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        ok(admin, "POST", "/api/members", Map.of("name", name, "email", email, "password", PASSWORD, "role", role));
        return email;
    }

    private String code(MockHttpSession admin) throws Exception {
        return ok(admin, "GET", "/api/dashboard", null).get("code").asText();
    }

    /** Signs in on one screen and returns where it leads, checking that only "/" opens a session. */
    private String enter(String email, String password, String as, String company) throws Exception {
        var session = new MockHttpSession();
        String next = mvc.perform(post("/login").session(session).with(csrf()).param("username", email).param("password", password)
                .param("as", as).param("company", company)).andReturn().getResponse().getRedirectedUrl();
        assertEquals("/".equals(next) ? 200 : 401, call(session, "GET", "/api/me", null).getStatus());
        return next;
    }

    private String page(String url) throws Exception {
        return mvc.perform(get(url)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void eachRoleSignsInOnlyOnItsOwnScreen() throws Exception {
        String owner = register();
        var admin = signIn(owner, PASSWORD);
        String company = code(admin);
        Map<String, String> accounts = Map.of("admin", add(admin, "Asha Admin", "ADMIN"),
                "manager", add(admin, "Mina Manager", "MANAGER"), "employee", add(admin, "Evan Employee", "MEMBER"));
        for (var account : accounts.entrySet()) {
            for (String as : new String[]{"owner", "admin", "manager", "employee"}) {
                String refused = "/login?refused&as=" + as + "&company=" + company;
                assertEquals(as.equals(account.getKey()) ? "/" : refused, enter(account.getValue(), PASSWORD, as, company));
            }
        }
        assertEquals("/", enter(owner, PASSWORD, "admin", company));
    }

    @Test
    void anAccountCannotUseAnotherCompanysScreen() throws Exception {
        String first = register(), second = register();
        String other = code(signIn(second, PASSWORD));
        assertEquals("/login?refused&as=admin&company=" + other, enter(first, PASSWORD, "admin", other));
        assertEquals("/login?refused&as=admin&company=no-such-company", enter(first, PASSWORD, "admin", "no-such-company"));
        assertEquals("/", enter(first, PASSWORD, "admin", ""));
        String manager = add(signIn(first, PASSWORD), "Mina Manager", "MANAGER");
        assertEquals("/login?refused&as=manager", enter(manager, PASSWORD, "manager", ""));
    }

    @Test
    void theApplicationOwnerScreenNeedsThePlatformRole() throws Exception {
        String email = register();
        assertEquals("/login?refused&as=owner", enter(email, PASSWORD, "owner", ""));
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.setPlatformRole("PLATFORM_OWNER");
        users.save(user);
        assertEquals("/", enter(email, PASSWORD, "owner", ""));
    }

    @Test
    void aWrongPasswordKeepsTheScreenAndSaysNothingAboutTheRole() throws Exception {
        String email = register();
        assertEquals("/login?error&as=manager&company=acme", enter(email, "wrong", "manager", "Acme"));
        assertEquals("/login?error", enter(email, "wrong", "<script>", ""));
    }

    @Test
    void theWrongScreenIsRefusedBeforeTheTwoFactorCode() throws Exception {
        String email = register();
        var session = signIn(email, PASSWORD);
        String company = code(session);
        String secret = ok(session, "POST", "/api/me/two-factor/setup", Map.of("password", PASSWORD)).get("secret").asText();
        ok(session, "POST", "/api/me/two-factor/enable", Map.of("code", Totp.code(secret, Totp.currentStep() - 1)));
        assertEquals("/login?refused&as=manager&company=" + company, enter(email, PASSWORD, "manager", company));
        assertEquals("/login/verify", enter(email, PASSWORD, "admin", company));
    }

    @Test
    void theScreenChangesWithTheModeAndCompany() throws Exception {
        var admin = signIn(register(), PASSWORD);
        String company = code(admin);
        String chooser = page("/login");
        for (String label : new String[]{"Application owner", "Company tech admin", "Company manager", "Employee / executive"}) {
            assertTrue(chooser.contains(label), label);
        }
        assertFalse(chooser.contains("name=\"password\""));
        assertTrue(page("/login?as=owner").contains("name=\"password\""));
        assertFalse(page("/login?as=manager").contains("name=\"password\""));
        assertTrue(page("/login?as=manager&company=nobody-here").contains("find a company"));
        String branded = page("/login?as=manager&company=" + company.toUpperCase());
        assertTrue(branded.contains("Test workspace") && branded.contains("name=\"password\"") && branded.contains("See who needs a hand."));
        assertTrue(page("/login?as=admin&nocode").contains("name=\"password\""));
        assertFalse(page("/login?as=employee&nocode").contains("name=\"password\""));
    }

    @Test
    void onlyAdminsChangeTheCompanyCode() throws Exception {
        var admin = signIn(register(), PASSWORD);
        var other = signIn(register(), PASSWORD);
        var manager = signIn(add(admin, "Mina Manager", "MANAGER"), PASSWORD);
        String wanted = "acme-" + UUID.randomUUID().toString().substring(0, 8);
        assertEquals(403, call(manager, "PATCH", "/api/company", Map.of("code", wanted)).getStatus());
        assertEquals(wanted, ok(admin, "PATCH", "/api/company", Map.of("code", wanted)).get("code").asText());
        assertEquals(wanted, code(admin));
        assertEquals(409, call(other, "PATCH", "/api/company", Map.of("code", wanted)).getStatus());
        for (String bad : new String[]{"", "ab", "two words", "a--b"}) {
            assertEquals(400, call(admin, "PATCH", "/api/company", Map.of("code", bad)).getStatus(), bad);
        }
    }

    @Test
    void companiesFromBeforeCodesExistedGetOne() throws Exception {
        String email = register();
        Long id = users.findByEmailIgnoreCase(email).orElseThrow().getId();
        var workspace = workspaces.findAll().stream().filter(w -> w.getOwnerId().equals(id)).findFirst().orElseThrow();
        workspace.setCompanyCode(null);
        workspace.setName("कंपनी");
        workspaces.save(workspace);
        codes.assignMissing();
        assertTrue(code(signIn(email, PASSWORD)).startsWith("company"));
    }

    @Test
    void eachRoleGetsItsOwnDashboard() throws Exception {
        var admin = signIn(register(), PASSWORD);
        var manager = signIn(add(admin, "Mina Manager", "MANAGER"), PASSWORD);
        var employee = signIn(add(admin, "Evan Employee", "MEMBER"), PASSWORD);
        JsonNode people = ok(admin, "GET", "/api/members", null);
        ok(admin, "PATCH", "/api/members/" + people.get(2).get("id"), Map.of("managerId", people.get(1).get("id")));
        long board = firstBoard(admin), todo = column(admin, board, 0), done = column(admin, board, 3);
        String late = LocalDate.now().minusDays(2).toString();
        createTask(admin, board, Map.of("title", "No date", "columnId", todo, "assignee", "Evan Employee"));
        createTask(admin, board, Map.of("title", "Late one", "columnId", todo, "assignee", "Evan Employee", "dueDate", late));
        createTask(admin, board, Map.of("title", "Finished", "columnId", done, "assignee", "Evan Employee", "dueDate", late));
        createTask(admin, board, Map.of("title", "Somebody else's", "columnId", todo, "assignee", "Mina Manager"));

        JsonNode company = ok(admin, "GET", "/api/dashboard", null);
        assertEquals("ADMIN", company.get("mode").asText());
        assertEquals(1, company.get("people").get("MANAGER").asInt());

        JsonNode team = ok(manager, "GET", "/api/dashboard", null);
        assertEquals("MANAGER", team.get("mode").asText());
        assertFalse(team.has("code"));
        JsonNode evan = team.get("team").get(0);
        assertEquals("Evan Employee", evan.get("name").asText());
        assertEquals("2 1 1", evan.get("open").asInt() + " " + evan.get("overdue").asInt() + " " + evan.get("done").asInt());

        JsonNode own = ok(employee, "GET", "/api/dashboard", null);
        assertEquals("EMPLOYEE", own.get("mode").asText());
        assertFalse(own.has("team"));
        assertEquals(3, own.get("summary").get("tasks").asInt());
        assertEquals(2, own.get("tasks").size());
        assertEquals("Late one", own.get("tasks").get(0).get("title").asText());
    }
}
