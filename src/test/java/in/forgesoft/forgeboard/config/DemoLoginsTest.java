package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.*;
import in.forgesoft.forgeboard.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class DemoLoginsTest {
    private static final String H2 = "jdbc:h2:file:./data/forgeboard", POSTGRES = "jdbc:postgresql://localhost/forgeboard";
    private static final Map<String, LoginMode> LOGINS = Map.of(DemoLogins.OWNER, LoginMode.OWNER, DemoLogins.ADMIN, LoginMode.ADMIN,
            DemoLogins.MANAGER, LoginMode.MANAGER, DemoLogins.EMPLOYEE, LoginMode.EMPLOYEE);

    @Autowired AppUserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMemberRepository members;
    @Autowired BoardRepository boards;
    @Autowired ColumnRepository columns;
    @Autowired TaskRepository tasks;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private void start(boolean demo, String database) {
        start(demo, database, "Demo@12345");
    }

    private void start(boolean demo, String database, String password) {
        new DemoLogins(users, workspaces, members, boards, columns, tasks, new CompanyCodes(workspaces, members), encoder,
                demo, password, database).run();
    }

    private AppUser user(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow();
    }

    @Test
    void makesOneWorkingLoginForEachTypeAndRepeatsSafely() {
        start(true, H2);
        long people = users.count(), work = tasks.count();
        start(true, H2);
        assertEquals(people, users.count());
        assertEquals(work, tasks.count());
        var codes = new CompanyCodes(workspaces, members);
        LOGINS.forEach((email, mode) -> {
            String company = mode.isForCompany() ? "demo-company" : "";
            assertTrue(user(email).isEnabled() && encoder.matches("Demo@12345", user(email).getPasswordHash()), email);
            assertTrue(codes.allows(user(email), new LoginTarget(mode, company)), email);
        });
    }

    @Test
    void aServerDatabaseGetsOnlyCompanyLoginsWithAPrivatePassword() {
        String secret = "a-long-private-password";
        start(true, POSTGRES, "too-short");
        assertEquals(0, users.count());
        start(true, POSTGRES, secret);
        assertTrue(users.findByEmailIgnoreCase(DemoLogins.OWNER).isEmpty());
        for (String email : List.of(DemoLogins.ADMIN, DemoLogins.MANAGER, DemoLogins.EMPLOYEE)) {
            assertTrue(user(email).isEnabled() && encoder.matches(secret, user(email).getPasswordHash()), email);
            assertEquals("USER", user(email).getPlatformRole());
        }
        start(false, POSTGRES, secret);
        assertFalse(user(DemoLogins.ADMIN).isEnabled());
    }

    @Test
    void neverWorksWithoutTheSettingOrOnAServerWithThePublicPassword() {
        start(true, POSTGRES);
        assertEquals(0, users.count());
        for (Runnable other : List.<Runnable>of(() -> start(false, H2), () -> start(true, POSTGRES))) {
            start(true, H2);
            other.run();
            LOGINS.keySet().forEach(email -> assertFalse(user(email).isEnabled(), email));
        }
    }

    @Test
    void anAddressSomebodyElseRegisteredIsNotPromoted() {
        AppUser stranger = new AppUser();
        stranger.setName("Stranger");
        stranger.setEmail(DemoLogins.OWNER);
        stranger.setPasswordHash(encoder.encode("their-own-password"));
        users.save(stranger);
        start(true, H2);
        assertEquals("USER", user(DemoLogins.OWNER).getPlatformRole());
    }
}
