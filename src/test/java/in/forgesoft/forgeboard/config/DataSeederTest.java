package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class DataSeederTest {
    private static final String EMAIL = "boss@example.com";
    private static final String OWNER_PASSWORD = "a-long-owner-password";

    @Autowired AppUserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMemberRepository members;
    @Autowired BoardRepository boards;
    @Autowired ColumnRepository columns;
    @Autowired TaskRepository tasks;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private void bootstrapPlatformOwner() throws Exception {
        new DataSeeder().seed(users, workspaces, members, boards, columns, tasks, encoder,
                false, "", "", true, EMAIL, OWNER_PASSWORD).run();
    }

    private void existingAccount(String password) {
        AppUser user = new AppUser();
        user.setName("Someone");
        user.setEmail(EMAIL);
        user.setPasswordHash(encoder.encode(password));
        users.save(user);
    }

    private String role() {
        return users.findByEmailIgnoreCase(EMAIL).orElseThrow().getPlatformRole();
    }

    @Test
    void createsThePlatformOwnerAndAcceptsARepeatRun() throws Exception {
        bootstrapPlatformOwner();
        bootstrapPlatformOwner();
        assertEquals("PLATFORM_OWNER", role());
    }

    @Test
    void doesNotPromoteAnAccountSomeoneElseRegistered() {
        existingAccount("the-squatters-password");
        assertThrows(IllegalStateException.class, this::bootstrapPlatformOwner);
        assertEquals("USER", role());
    }

    @Test
    void promotesAnExistingAccountWhenThePasswordMatches() throws Exception {
        existingAccount(OWNER_PASSWORD);
        bootstrapPlatformOwner();
        assertEquals("PLATFORM_OWNER", role());
    }

    @Test
    void demoAccountIsOffByDefault() throws Exception {
        var settings = new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yml")).get(0);
        assertEquals("${DEMO_USER_ENABLED:false}", String.valueOf(settings.getProperty("app.demo.enabled")));
    }
}
