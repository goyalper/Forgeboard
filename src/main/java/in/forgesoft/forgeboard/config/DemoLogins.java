package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import in.forgesoft.forgeboard.service.CompanyCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * One demo login for each sign-in type, while the demo setting is on. The default password is public, so on a server
 * database they need a private one (DEMO_USER_PASSWORD), and the application owner, who sees every company, is left out.
 * Any other start disables them.
 */
@Component
public class DemoLogins implements CommandLineRunner {
    static final String OWNER = "owner@demo.test", ADMIN = "admin@demo.test", MANAGER = "manager@demo.test", EMPLOYEE = "employee@demo.test";
    static final String PUBLIC_PASSWORD = "Demo@12345";
    private static final int MIN_PRIVATE_LENGTH = 16;
    private static final Logger log = LoggerFactory.getLogger(DemoLogins.class);

    private final AppUserRepository users;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final BoardRepository boards;
    private final ColumnRepository columns;
    private final TaskRepository tasks;
    private final CompanyCodes codes;
    private final PasswordEncoder encoder;
    private final boolean active, local;
    private final String password;

    public DemoLogins(AppUserRepository users, WorkspaceRepository workspaces, WorkspaceMemberRepository members,
                      BoardRepository boards, ColumnRepository columns, TaskRepository tasks, CompanyCodes codes, PasswordEncoder encoder,
                      @Value("${app.demo.enabled:false}") boolean enabled, @Value("${app.demo.password:Demo@12345}") String password,
                      @Value("${spring.datasource.url:}") String database) {
        this.users = users;
        this.workspaces = workspaces;
        this.members = members;
        this.boards = boards;
        this.columns = columns;
        this.tasks = tasks;
        this.codes = codes;
        this.encoder = encoder;
        this.local = database.startsWith("jdbc:h2:");
        this.active = enabled && (local || (password.length() >= MIN_PRIVATE_LENGTH && !password.equals(PUBLIC_PASSWORD)));
        this.password = password;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!active) {
            disable(OWNER, ADMIN, MANAGER, EMPLOYEE);
            return;
        }
        if (!local) disable(OWNER);
        AppUser owner = local ? account(OWNER, "Omar Owner") : null, admin = account(ADMIN, "Tara Techadmin");
        AppUser manager = account(MANAGER, "Maya Manager"), employee = account(EMPLOYEE, "Esha Employee");
        if (owner != null) {
            owner.setPlatformRole("PLATFORM_OWNER");
            users.save(owner);
            if (members.findFirstByUserIdOrderById(owner.getId()).isEmpty()) company("Demo Application Owner", owner);
        }
        if (manager != null && employee != null) putInDepartment(manager, employee);
        if (admin == null || members.findFirstByUserIdOrderById(admin.getId()).isPresent()) return;
        Workspace company = company("Demo Company", admin);
        if (manager != null) join(company, manager, "MANAGER");
        if (employee != null) join(company, employee, "MEMBER");
        if (manager != null && employee != null) putInDepartment(manager, employee);
        sampleWork(company, admin);
    }

    private void disable(String... emails) {
        for (String email : emails) users.findByEmailIgnoreCase(email).filter(AppUser::isEnabled).ifPresent(user -> {
            user.setEnabled(false);
            users.save(user);
        });
    }

    /** The demo account, created if needed; null if somebody else has registered that address. */
    private AppUser account(String email, String name) {
        AppUser user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) {
            user = new AppUser();
            user.setName(name);
            user.setEmail(email);
            user.setPasswordHash(encoder.encode(password));
        } else if (!encoder.matches(password, user.getPasswordHash())) {
            log.warn("{} already exists with another password, so the demo setup left it alone.", email);
            return null;
        }
        user.setEnabled(true);
        return users.save(user);
    }

    private Workspace company(String name, AppUser owner) {
        Workspace workspace = new Workspace();
        workspace.setName(name);
        workspace.setOwnerId(owner.getId());
        codes.assign(workspace);
        workspace = workspaces.save(workspace);
        join(workspace, owner, "OWNER");
        return workspace;
    }

    private void join(Workspace workspace, AppUser user, String role) {
        if (members.findFirstByUserIdOrderById(user.getId()).isPresent()) return;
        WorkspaceMember member = new WorkspaceMember();
        member.setWorkspaceId(workspace.getId());
        member.setUserId(user.getId());
        member.setRole(role);
        members.save(member);
    }

    /** Also covers demo companies created before departments existed. */
    private void putInDepartment(AppUser manager, AppUser employee) {
        WorkspaceMember head = members.findFirstByUserIdOrderById(manager.getId()).orElse(null);
        WorkspaceMember member = members.findFirstByUserIdOrderById(employee.getId()).orElse(null);
        if (head == null || member == null || member.getManagerId() != null || !"MANAGER".equals(head.getRole())
                || !"MEMBER".equals(member.getRole()) || !head.getWorkspaceId().equals(member.getWorkspaceId())) return;
        if (head.getDepartment() == null) head.setDepartment("Client services");
        member.setManagerId(manager.getId());
        members.save(head);
        members.save(member);
    }

    private void sampleWork(Workspace company, AppUser admin) {
        Board board = new Board();
        board.setWorkspaceId(company.getId());
        board.setName("Client onboarding");
        board.setDescription("Sample work for the demo logins.");
        board = boards.save(board);
        String[] names = {"To do", "In progress", "Review", "Done"};
        Long[] groups = new Long[names.length];
        for (int i = 0; i < names.length; i++) {
            BoardColumn column = new BoardColumn();
            column.setBoardId(board.getId());
            column.setName(names[i]);
            column.setPosition(i);
            groups[i] = columns.save(column).getId();
        }
        task(board, groups[1], admin, "Call the client back", "Esha Employee", "URGENT", -1);
        task(board, groups[0], admin, "Send the quotation", "Esha Employee", "HIGH", 1);
        task(board, groups[0], admin, "Prepare the slides", "Esha Employee, Maya Manager", "MEDIUM", 4);
        task(board, groups[3], admin, "Collect the documents", "Esha Employee", "MEDIUM", -3);
        task(board, groups[2], admin, "Review the contract", "Maya Manager", "HIGH", 2);
        task(board, groups[0], admin, "Update the price list", null, "LOW", null);
    }

    private void task(Board board, Long group, AppUser by, String title, String assignee, String priority, Integer dueInDays) {
        Task task = new Task();
        task.setBoardId(board.getId());
        task.setColumnId(group);
        task.setTitle(title);
        if (assignee != null) {
            task.setAssignee(assignee);
            members.findByWorkspaceId(board.getWorkspaceId()).forEach(m -> users.findById(m.getUserId())
                    .filter(u -> List.of(assignee.split(", ")).contains(u.getName())).ifPresent(u -> task.getAssigneeIds().add(u.getId())));
        }
        task.setPriority(priority);
        if (dueInDays != null) task.setDueDate(LocalDate.now().plusDays(dueInDays));
        task.setCreatedBy(by.getId());
        tasks.save(task);
    }
}
