package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Runs the real app, including sign-in sessions, against an in-memory database. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:forgeboard-test;DB_CLOSE_DELAY=-1",
        "app.demo.enabled=false", "app.platform-owner.enabled=false", "spring.mail.host=", "app.google.client-id="})
@AutoConfigureMockMvc
abstract class ApiTestBase {
    static final String PASSWORD = "Password123!";

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    private final ObjectMapper json = new ObjectMapper();

    /** Registers a new account with its own workspace and returns its email. */
    String register() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/register").with(csrf()).param("name", "Test User").param("email", email)
                .param("password", PASSWORD).param("workspace", "Test workspace"));
        return email;
    }

    MockHttpSession signIn(String email, String password) throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/login").with(csrf())
                .param("username", email).param("password", password)).andReturn().getRequest().getSession(false);
        assertNotNull(session, "sign-in should create a session");
        return session;
    }

    MockHttpServletResponse call(MockHttpSession session, String method, String path, Object body) throws Exception {
        var call = request(HttpMethod.valueOf(method), path).session(session).with(csrf());
        if (body != null) call.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(call).andReturn().getResponse();
    }

    JsonNode ok(MockHttpSession session, String method, String path, Object body) throws Exception {
        MockHttpServletResponse response = call(session, method, path, body);
        String text = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(2, response.getStatus() / 100, method + " " + path + " -> " + response.getStatus() + " " + text);
        return text.isEmpty() ? null : json.readTree(text);
    }

    long firstBoard(MockHttpSession session) throws Exception {
        return ok(session, "GET", "/api/boards", null).get(0).get("id").asLong();
    }

    /** Columns of a new account's board: To do, In progress, Review, Done. */
    long column(MockHttpSession session, long board, int index) throws Exception {
        return ok(session, "GET", "/api/boards/" + board + "/columns", null).get(index).get("id").asLong();
    }

    long createTask(MockHttpSession session, long board, Map<String, Object> body) throws Exception {
        return ok(session, "POST", "/api/boards/" + board + "/tasks", body).get("id").asLong();
    }
}
