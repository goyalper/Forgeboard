package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import in.forgesoft.forgeboard.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

/** The signed-in person's own profile, sign-in methods and email choices. */
@RestController
@RequestMapping("/api/me")
public class ProfileController {
    private static final String SETUP_SECRET = ProfileController.class.getName() + ".twoFactorSecret";

    private final WorkspaceService current;
    private final AppUserRepository users;
    private final WorkspaceMemberRepository members;
    private final BoardRepository boards;
    private final TaskRepository tasks;
    private final PasswordEncoder encoder;
    private final TwoFactorService twoFactor;
    private final SignInService signIn;
    private final ActivityNotifier notifier;
    private final PlanService plans;
    private final boolean googleAvailable;

    public ProfileController(WorkspaceService current, AppUserRepository users, WorkspaceMemberRepository members,
                             BoardRepository boards, TaskRepository tasks, PasswordEncoder encoder,
                             TwoFactorService twoFactor, SignInService signIn, ActivityNotifier notifier, PlanService plans,
                             ObjectProvider<ClientRegistrationRepository> googleClient) {
        this.current = current;
        this.users = users;
        this.members = members;
        this.boards = boards;
        this.tasks = tasks;
        this.encoder = encoder;
        this.twoFactor = twoFactor;
        this.signIn = signIn;
        this.notifier = notifier;
        this.plans = plans;
        this.googleAvailable = googleClient.getIfAvailable() != null;
    }

    @GetMapping
    public Map<String, Object> me() {
        AppUser u = current.currentUser();
        Workspace w = current.currentWorkspace();
        Map<String, Object> me = new LinkedHashMap<>();
        me.put("id", u.getId());
        me.put("name", u.getName());
        me.put("email", u.getEmail());
        me.put("role", current.currentMembership().getRole());
        me.put("canSetUpBoards", plans.canSetUpBoards());
        me.put("platformRole", u.getPlatformRole());
        me.put("avatarColor", u.getAvatarColor());
        me.put("workspace", Map.of("id", w.getId(), "name", w.getName()));
        me.put("jobTitle", blankIfNull(u.getJobTitle()));
        me.put("phone", blankIfNull(u.getPhone()));
        me.put("location", blankIfNull(u.getLocation()));
        me.put("bio", blankIfNull(u.getBio()));
        me.put("createdAt", u.getCreatedAt());
        me.put("hasPassword", u.hasPassword());
        me.put("googleConnected", u.getGoogleSubject() != null);
        me.put("googleAvailable", googleAvailable);
        me.put("twoFactor", u.hasTwoFactor());
        me.put("recoveryCodesLeft", twoFactor.recoveryCodesLeft(u));
        me.put("emailConfigured", notifier.emailConfigured());
        me.put("emails", Arrays.stream(EmailCategory.values()).collect(Collectors.toMap(Enum::name, c -> !c.mutedBy(u))));
        return me;
    }

    @PatchMapping
    @Transactional
    public Map<String, Object> updateMe(@RequestBody Map<String, Object> body) {
        AppUser u = current.currentUser();
        if (body.get("name") != null) {
            String name = text(body, "name", 120);
            if (name.length() < 2) throw bad("Enter your name.");
            renameAssignments(u, name);
            u.setName(name);
        }
        if (body.get("avatarColor") != null) {
            String color = text(body, "avatarColor", 7);
            if (!color.matches("#[0-9a-fA-F]{6}")) throw bad("Choose one of the avatar colours.");
            u.setAvatarColor(color);
        }
        if (body.containsKey("jobTitle")) u.setJobTitle(text(body, "jobTitle", 120));
        if (body.containsKey("phone")) u.setPhone(text(body, "phone", 40));
        if (body.containsKey("location")) u.setLocation(text(body, "location", 120));
        if (body.containsKey("bio")) u.setBio(text(body, "bio", 500));
        if (body.get("emails") instanceof Map<?, ?> choices) {
            for (EmailCategory category : EmailCategory.values()) {
                if (choices.get(category.name()) instanceof Boolean wanted) category.setMuted(u, !wanted);
            }
        }
        users.save(u);
        return me();
    }

    /** Tasks store their assignee by name, so a new name has to follow or the tasks stop being theirs. */
    private void renameAssignments(AppUser user, String name) {
        String old = user.getName();
        if (old.equals(name)) return;
        Long workspace = current.currentWorkspace().getId();
        boolean shared = members.findByWorkspaceId(workspace).stream()
                .filter(m -> !m.getUserId().equals(user.getId()))
                .anyMatch(m -> users.findById(m.getUserId()).filter(other -> other.getName().equalsIgnoreCase(old)).isPresent());
        if (shared) return;
        List<Long> ids = boards.findByWorkspaceIdAndArchivedFalseOrderById(workspace).stream().map(Board::getId).toList();
        if (ids.isEmpty()) return;
        for (Task task : tasks.findByBoardIdInOrderById(ids)) {
            if (old.equalsIgnoreCase(task.getAssignee())) task.setAssignee(name);
        }
    }

    /** Every other session ends, because it was opened with the old password. */
    @PostMapping("/password")
    public Map<String, String> changePassword(@RequestBody Map<String, String> body, HttpServletRequest request, HttpServletResponse response) {
        AppUser u = current.currentUser();
        if (!u.hasPassword()) throw bad("This account signs in with Google and has no password.");
        if (!encoder.matches(body.getOrDefault("currentPassword", ""), u.getPasswordHash())) throw bad("Current password is incorrect.");
        String next = body.getOrDefault("newPassword", "");
        if (next.length() < 10) throw bad("Use at least 10 characters for the new password.");
        u.setPasswordHash(encoder.encode(next));
        signIn.keepSignedIn(users.save(u), request, response);
        notifier.security(u, "Your password was changed", "Your ForgeBoard password was just changed, and other devices were signed out.");
        return Map.of("message", "Password updated. Other devices have been signed out.");
    }

    @PostMapping("/two-factor/setup")
    public Map<String, String> setUpTwoFactor(@RequestBody Map<String, String> body, HttpSession session) {
        AppUser u = current.currentUser();
        if (u.hasTwoFactor()) throw bad("Two-factor authentication is already on.");
        requirePassword(u, body);
        String secret = Totp.newSecret();
        session.setAttribute(SETUP_SECRET, secret);
        return Map.of("secret", secret, "qr", twoFactor.qrSvg(twoFactor.setupUri(u, secret)));
    }

    @PostMapping("/two-factor/enable")
    public Map<String, Object> enableTwoFactor(@RequestBody Map<String, String> body, HttpServletRequest request, HttpServletResponse response) {
        AppUser u = current.currentUser();
        HttpSession session = request.getSession();
        if (u.hasTwoFactor() || !(session.getAttribute(SETUP_SECRET) instanceof String secret)) {
            throw bad("Start the two-factor setup again.");
        }
        List<String> codes = twoFactor.enable(u, secret, body.getOrDefault("code", ""));
        session.removeAttribute(SETUP_SECRET);
        signIn.keepSignedIn(u, request, response);
        notifier.security(u, "Two-factor authentication is on", "Signing in now also needs a code from your authenticator app. Other devices were signed out.");
        return Map.of("recoveryCodes", codes);
    }

    @PostMapping("/two-factor/disable")
    public Map<String, String> disableTwoFactor(@RequestBody Map<String, String> body, HttpServletRequest request, HttpServletResponse response) {
        AppUser u = confirmWithCode(body);
        twoFactor.disable(u);
        signIn.keepSignedIn(u, request, response);
        notifier.security(u, "Two-factor authentication is off", "Your account is now protected by your usual sign-in only.");
        return Map.of("message", "Two-factor authentication is off.");
    }

    @PostMapping("/two-factor/recovery-codes")
    public Map<String, Object> newRecoveryCodes(@RequestBody Map<String, String> body) {
        AppUser u = confirmWithCode(body);
        List<String> codes = twoFactor.replaceRecoveryCodes(u);
        notifier.security(u, "New recovery codes created", "Your old recovery codes no longer work.");
        return Map.of("recoveryCodes", codes);
    }

    @DeleteMapping("/google")
    public Map<String, String> disconnectGoogle() {
        AppUser u = current.currentUser();
        if (!u.hasPassword()) throw bad("Google is the only way to sign in to this account, so it can't be disconnected.");
        u.setGoogleSubject(null);
        users.save(u);
        notifier.security(u, "Google sign-in disconnected", "Sign in with your email and password from now on.");
        return Map.of("message", "Google disconnected.");
    }

    private AppUser confirmWithCode(Map<String, String> body) {
        AppUser u = current.currentUser();
        if (!u.hasTwoFactor()) throw bad("Two-factor authentication is not on.");
        requirePassword(u, body);
        if (twoFactor.use(u.getId(), body.getOrDefault("code", "")) == TwoFactorService.Result.REJECTED) {
            throw bad("That code isn't valid. Enter the newest code from your app, or an unused recovery code.");
        }
        return current.currentUser();
    }

    /** Google-only accounts have no password to ask for. */
    private void requirePassword(AppUser u, Map<String, String> body) {
        if (u.hasPassword() && !encoder.matches(body.getOrDefault("password", ""), u.getPasswordHash())) throw bad("Password is incorrect.");
    }

    private static String text(Map<String, Object> body, String key, int max) {
        String value = body.get(key) == null ? "" : String.valueOf(body.get(key)).trim();
        if (value.length() > max) throw bad("Keep this to " + max + " characters or fewer.");
        return value;
    }

    private static String blankIfNull(String value) {
        return value == null ? "" : value;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
