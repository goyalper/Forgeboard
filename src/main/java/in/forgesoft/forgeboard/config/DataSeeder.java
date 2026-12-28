package in.forgesoft.forgeboard.config;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataSeeder {
    @Bean
    CommandLineRunner seed(AppUserRepository users,
                           WorkspaceRepository workspaces,
                           WorkspaceMemberRepository members,
                           BoardRepository boards,
                           ColumnRepository columns,
                           TaskRepository tasks,
                           PasswordEncoder encoder,
                           @Value("${app.demo.enabled:false}") boolean demoEnabled,
                           @Value("${app.demo.email:owner@forgesoft.in}") String demoEmail,
                           @Value("${app.demo.password:Demo@12345}") String demoPassword,
                           @Value("${app.platform-owner.enabled:false}") boolean platformEnabled,
                           @Value("${app.platform-owner.email:}") String platformEmail,
                           @Value("${app.platform-owner.password:}") String platformPassword) {
        return args -> {
            if (demoEnabled) ensureAccount("ForgeSoft Demo Owner", demoEmail, demoPassword, false,
                    users, workspaces, members, boards, columns, tasks, encoder);
            if (platformEnabled) {
                if (platformEmail == null || platformEmail.isBlank() || platformPassword == null || platformPassword.length() < 16) {
                    throw new IllegalStateException("Set PLATFORM_OWNER_EMAIL and a PLATFORM_OWNER_PASSWORD with at least 16 characters.");
                }
                ensureAccount("ForgeSoft Platform Owner", platformEmail, platformPassword, true,
                        users, workspaces, members, boards, columns, tasks, encoder);
            }
        };
    }

    private void ensureAccount(String name, String email, String password, boolean platformOwner,
                               AppUserRepository users, WorkspaceRepository workspaces,
                               WorkspaceMemberRepository members, BoardRepository boards,
                               ColumnRepository columns, TaskRepository tasks, PasswordEncoder encoder) {
        if (email == null || email.isBlank()) return;
        AppUser user = users.findByEmailIgnoreCase(email).orElseGet(() -> {
            AppUser created = new AppUser();
            created.setName(name);
            created.setEmail(email);
            created.setPasswordHash(encoder.encode(password));
            return users.save(created);
        });
        if (platformOwner && !"PLATFORM_OWNER".equals(user.getPlatformRole())) {
            // Sign-up does not verify email ownership, so whoever registered this address may not be the owner.
            if (!encoder.matches(password, user.getPasswordHash())) {
                throw new IllegalStateException("An account already exists for PLATFORM_OWNER_EMAIL with a different password. "
                        + "It was not promoted. If it is yours, set PLATFORM_OWNER_PASSWORD to its current password; otherwise use another email.");
            }
            user.setPlatformRole("PLATFORM_OWNER");
            users.save(user);
        } else if (!platformOwner && "PLATFORM_OWNER".equals(user.getPlatformRole())) {
            // A demo workspace owner must never retain platform-wide privileges.
            user.setPlatformRole("USER");
            users.save(user);
        }
        if (members.findFirstByUserIdOrderById(user.getId()).isPresent()) return;
        Workspace workspace = new Workspace();
        workspace.setName(platformOwner ? "ForgeSoft Internal" : name + " Workspace");
        workspace.setOwnerId(user.getId());
        workspace = workspaces.save(workspace);
        WorkspaceMember member = new WorkspaceMember();
        member.setWorkspaceId(workspace.getId());
        member.setUserId(user.getId());
        member.setRole("OWNER");
        members.save(member);
        Board board = new Board();
        board.setWorkspaceId(workspace.getId());
        board.setName("Getting started");
        board.setDescription("Your team's first board.");
        board = boards.save(board);
        String[] labels = {"To do", "In progress", "Review", "Done"};
        Long[] columnIds = new Long[labels.length];
        for (int i = 0; i < labels.length; i++) {
            BoardColumn column = new BoardColumn();
            column.setBoardId(board.getId());
            column.setName(labels[i]);
            column.setPosition(i);
            columnIds[i] = columns.save(column).getId();
        }
        String[] sampleTitles = {"Set up your workspace", "Invite your first teammate", "Plan your next milestone"};
        for (int i = 0; i < sampleTitles.length; i++) {
            Task task = new Task();
            task.setBoardId(board.getId());
            task.setColumnId(columnIds[0]);
            task.setPosition(i);
            task.setTitle(sampleTitles[i]);
            task.setDescription("Open this task to add a description, checklist, comments, and files.");
            task.setPriority(i == 0 ? "HIGH" : "MEDIUM");
            task.setAssignee(user.getName());
            task.setCreatedBy(user.getId());
            tasks.save(task);
        }
    }
}
