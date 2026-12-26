package in.forgesoft.forgeboard;

import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

class GoogleLoginDisabledTest extends ApiTestBase {
    @Test
    void googleButtonIsHiddenWithoutCredentials() throws Exception {
        mvc.perform(get("/login")).andExpect(content().string(not(containsString("oauth2"))));
    }
}
