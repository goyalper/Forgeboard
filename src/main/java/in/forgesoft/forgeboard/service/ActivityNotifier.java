package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Tells people about activity that concerns them, in the app and by email. Nobody is told about their own actions.
 * Work happens in the background after the change is committed, so it can neither slow down nor undo the change.
 */
@Service
public class ActivityNotifier {
    private static final Logger log = LoggerFactory.getLogger(ActivityNotifier.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH);

    private final AppUserRepository users;
    private final WorkspaceMemberRepository members;
    private final WorkspaceRepository workspaces;
    private final BoardRepository boards;
    private final ColumnRepository columns;
    private final TaskCommentRepository comments;
    private final NotificationRepository notifications;
    private final EmailService email;
    private final TaskAccess access;
    private final String supportEmail;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(1000),
            job -> new Thread(job, "activity-notifier"),
            (job, pool) -> log.warn("Too many notifications are waiting; one was dropped."));

    public ActivityNotifier(AppUserRepository users, WorkspaceMemberRepository members, WorkspaceRepository workspaces,
                            BoardRepository boards, ColumnRepository columns, TaskCommentRepository comments,
                            NotificationRepository notifications, EmailService email, TaskAccess access,
                            @Value("${app.support-email:support@forgesoft.in}") String supportEmail) {
        this.users = users;
        this.access = access;
        this.members = members;
        this.workspaces = workspaces;
        this.boards = boards;
        this.columns = columns;
        this.comments = comments;
        this.notifications = notifications;
        this.email = email;
        this.supportEmail = supportEmail;
    }

    @PreDestroy
    void stop() throws InterruptedException {
        worker.shutdown();
        worker.awaitTermination(15, TimeUnit.SECONDS);
    }

    public boolean emailConfigured() {
        return email.configured();
    }

    // ---- Tasks

    public void taskAssigned(Task task, AppUser actor) {
        assigned(task, actor, Set.of());
    }

    private void assigned(Task task, AppUser actor, Set<Long> already) {
        later(() -> assignees(task).stream().filter(not(actor)).filter(to -> !already.contains(to.getId()))
                .forEach(to -> tell(to, EmailCategory.ASSIGNED, "TASK_ASSIGNED", task,
                        "Assigned to you", actor.getName() + " assigned you a task",
                        "Hi " + firstName(to) + ", this one is yours now.", List.of(), null)));
    }

    /** Covers edits, moves and new files. New assignees, those not in "before", get the "assigned to you" message instead. */
    public void taskChanged(Task task, AppUser actor, List<TaskChange> changes, Set<Long> before) {
        if (changes.isEmpty()) return;
        assigned(task, actor, before);
        later(() -> {
            Set<AppUser> people = followers(task, actor);
            people.removeIf(p -> task.getAssigneeIds().contains(p.getId()) && !before.contains(p.getId()));
            boolean finished = isDone(task) && changes.stream().anyMatch(c -> "Group".equals(c.getField()));
            for (AppUser to : people) {
                tell(to, EmailCategory.UPDATES, finished ? "TASK_COMPLETED" : "TASK_UPDATED", task,
                        finished ? "Task completed" : "Task updated",
                        actor.getName() + (finished ? " completed a task" : " updated a task"),
                        "Hi " + firstName(to) + ", here is what changed.", changes, null);
            }
        });
    }

    public void taskDeleted(Task task, AppUser actor) {
        later(() -> {
            for (AppUser to : followers(task, actor)) {
                tell(to, EmailCategory.UPDATES, "TASK_DELETED", task, "Task deleted", actor.getName() + " deleted a task",
                        "Hi " + firstName(to) + ", this task is no longer on the board.", List.of(), null);
            }
        });
    }

    public void commented(Task task, AppUser actor, String text) {
        later(() -> {
            Set<AppUser> people = followers(task, actor);
            for (TaskComment earlier : comments.findByTaskIdOrderByCreatedAtAsc(task.getId())) {
                member(earlier.getUserId(), task).filter(not(actor)).filter(p -> sees(p, task)).ifPresent(people::add);
            }
            for (AppUser to : people) {
                tell(to, EmailCategory.COMMENTS, "COMMENT_ADDED", task, "New comment", actor.getName() + " commented on a task",
                        "Hi " + firstName(to) + ", there is a new comment on a task you follow.", List.of(), new Email.Quote(actor.getName(), text));
            }
        });
    }

    /** Sent once per task and person, by the hourly reminder check. */
    public void dueTomorrow(Task task) {
        List<AppUser> people = task.isGeneral() ? member(task.getCreatedBy(), task).stream().toList() : assignees(task);
        people.forEach(to -> {
            if (notifications.existsByTaskIdAndUserIdAndType(task.getId(), to.getId(), "TASK_DUE_TOMORROW")) return;
            tell(to, EmailCategory.REMINDERS, "TASK_DUE_TOMORROW", task, "Reminder", "Task due tomorrow",
                    "Hi " + firstName(to) + ", a quick heads-up before the deadline.", List.of(), null);
        });
    }

    // ---- Accounts and support

    public void welcome(AppUser user, String workspaceName) {
        mail(user.getEmail(), Email.plain("Welcome to ForgeBoard", "Welcome", "Your workspace is ready, " + firstName(user),
                "“" + workspaceName + "” is set up with a first board. Add a task, invite your team, and press ? any time to see the keyboard shortcuts.",
                "Open your workspace", "/"));
    }

    public void addedToWorkspace(AppUser user, Workspace workspace, String role, AppUser actor) {
        String workspaceName = workspace.getName();
        mail(user.getEmail(), Email.plain("You were added to " + workspaceName, "Welcome", actor.getName() + " added you to " + workspaceName,
                "Hi " + firstName(user) + ", an account was created for you with this email address. Ask " + actor.getName()
                        + " for your first password, then change it from your profile.", "Sign in", "/login?as=" + LoginMode.forRole(role).getKey() + "&company=" + workspace.getCompanyCode()));
    }

    public void security(AppUser user, String title, String text) {
        mail(user.getEmail(), Email.plain(title, "Account security", title,
                "Hi " + firstName(user) + ". " + text + " If this wasn't you, change your password and contact your workspace admin.",
                "Review your profile", "/?view=profile"));
    }

    public void ticketOpened(SupportTicket ticket, AppUser requester) {
        mail(supportEmail, new Email("Support request #" + ticket.getId() + ": " + ticket.getSubject(), "Support request", ticket.getSubject(),
                "From " + requester.getEmail() + ", workspace #" + ticket.getWorkspaceId() + ", category " + ticket.getCategory() + ".",
                null, List.of(), new Email.Quote(requester.getName(), ticket.getMessage()), "Open support requests", "/?view=support", false));
    }

    public void ticketResolved(SupportTicket ticket) {
        users.findById(ticket.getUserId()).ifPresent(user -> mail(user.getEmail(), Email.plain("Resolved: " + ticket.getSubject(), "Support",
                "Your request was resolved", "Hi " + firstName(user) + ", we marked “" + ticket.getSubject() + "” as resolved. Open a new request if anything is still wrong.",
                "View your requests", "/?view=support")));
    }

    // ---- Delivery

    private void mail(String to, Email message) {
        later(() -> email.send(to, message));
    }

    private void later(Runnable job) {
        Runnable safe = () -> {
            try {
                job.run();
            } catch (RuntimeException e) {
                log.warn("Could not deliver a notification", e);
            }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            worker.execute(safe);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                worker.execute(safe);
            }
        });
    }

    private void tell(AppUser to, EmailCategory category, String type, Task task, String label, String heading, String intro,
                      List<TaskChange> changes, Email.Quote quote) {
        Board board = boards.findById(task.getBoardId()).orElse(null);
        if (board == null) return;
        boolean deleted = "TASK_DELETED".equals(type);
        // One entry per task, person and type (the table enforces it): repeats bring it back to the top as unread.
        AppNotification entry = notifications.findByTaskIdAndUserIdAndType(task.getId(), to.getId(), type).orElseGet(AppNotification::new);
        entry.setWorkspaceId(board.getWorkspaceId());
        entry.setUserId(to.getId());
        entry.setTaskId(task.getId());
        entry.setType(type);
        entry.setTitle(cut(heading, 180));
        entry.setMessage(cut("“" + task.getTitle() + "”" + (quote == null ? "" : ": " + quote.text()), 1000));
        entry.setRead(false);
        entry.setCreatedAt(Instant.now());
        notifications.save(entry);

        if (category.mutedBy(to)) return;
        LocalDate due = task.getDueDate();
        String group = task.getColumnId() == null ? null : columns.findById(task.getColumnId()).map(BoardColumn::getName).orElse(null);
        email.send(to.getEmail(), new Email(cut(label + ": " + task.getTitle(), 150), label, heading, intro,
                new Email.TaskCard(task.getTitle(), board.getName(), group, task.getPriority(), task.getAssignee(), due == null ? null : due.format(DATE)),
                changes, quote, deleted ? "Open the board" : "Open task", deleted ? "/?view=board" : "/?task=" + task.getId(), true));
    }

    // ---- People

    /** The assignees and the creator, except the person who acted and anyone who can no longer see the task. */
    private Set<AppUser> followers(Task task, AppUser actor) {
        Set<AppUser> people = new TreeSet<>(Comparator.comparing(AppUser::getId));
        assignees(task).stream().filter(not(actor)).forEach(people::add);
        member(task.getCreatedBy(), task).filter(not(actor)).filter(p -> sees(p, task)).ifPresent(people::add);
        return people;
    }

    private List<AppUser> assignees(Task task) {
        return task.getAssigneeIds().stream().map(id -> member(id, task)).flatMap(Optional::stream).toList();
    }

    private boolean sees(AppUser user, Task task) {
        return members.findFirstByUserIdOrderById(user.getId()).filter(m -> access.viewer(m).sees(task)).isPresent();
    }

    /** Empty for people who have left the workspace, who must not keep hearing about its tasks. */
    private Optional<AppUser> member(Long userId, Task task) {
        if (userId == null) return Optional.empty();
        return workspaceOf(task).filter(workspace -> members.existsByWorkspaceIdAndUserId(workspace, userId))
                .flatMap(workspace -> users.findById(userId)).filter(AppUser::isEnabled);
    }

    private Optional<Long> workspaceOf(Task task) {
        return boards.findById(task.getBoardId()).map(Board::getWorkspaceId);
    }

    private boolean isDone(Task task) {
        return columns.isDone(task.getColumnId());
    }

    private static java.util.function.Predicate<AppUser> not(AppUser actor) {
        return user -> !user.getId().equals(actor.getId());
    }

    private static String firstName(AppUser user) {
        return user.getName().trim().split("\\s+")[0];
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
