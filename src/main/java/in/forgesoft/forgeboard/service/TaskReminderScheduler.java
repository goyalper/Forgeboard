package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;

@Service
public class TaskReminderScheduler {
    private final TaskRepository tasks;
    private final BoardRepository boards;
    private final ColumnRepository columns;
    private final WorkspaceMemberRepository members;
    private final AppUserRepository users;
    private final NotificationRepository notifications;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final String mailHost;
    private final ZoneId zoneId;

    public TaskReminderScheduler(TaskRepository tasks, BoardRepository boards,
                                 ColumnRepository columns, WorkspaceMemberRepository members,
                                 AppUserRepository users, NotificationRepository notifications,
                                 ObjectProvider<JavaMailSender> mailSender,
                                 @Value("${spring.mail.host:}") String mailHost,
                                 @Value("${app.time-zone:Asia/Kolkata}") String timeZone) {
        this.tasks = tasks;
        this.boards = boards;
        this.columns = columns;
        this.members = members;
        this.users = users;
        this.notifications = notifications;
        this.mailSender = mailSender;
        this.mailHost = mailHost;
        this.zoneId = ZoneId.of(timeZone);
    }

    // Check hourly so tasks created or changed after the morning check still get a one-day-ahead reminder.
    @Scheduled(cron = "0 0 * * * *", zone = "${app.time-zone:Asia/Kolkata}")
    @Transactional
    public void sendTomorrowDueReminders() {
        LocalDate tomorrow = LocalDate.now(zoneId).plusDays(1);
        for (Task task : tasks.findByReminderEnabledTrueAndDueDate(tomorrow)) {
            Board board = boards.findById(task.getBoardId()).orElse(null);
            if (board == null || isDone(task)) continue;

            AppUser recipient = resolveRecipient(task, board);
            if (recipient == null) continue;
            if (notifications.existsByTaskIdAndUserIdAndType(task.getId(), recipient.getId(), "TASK_DUE_TOMORROW")) continue;

            AppNotification notification = new AppNotification();
            notification.setWorkspaceId(board.getWorkspaceId());
            notification.setUserId(recipient.getId());
            notification.setTaskId(task.getId());
            notification.setType("TASK_DUE_TOMORROW");
            notification.setTitle("Task due tomorrow");
            notification.setMessage("“" + task.getTitle() + "” is due on " + tomorrow.format(DateTimeFormatter.ofPattern("MMM d, yyyy")) + ".");
            notifications.save(notification);
            sendEmail(recipient, task, tomorrow);
        }
    }

    private boolean isDone(Task task) {
        if (task.getColumnId() == null) return false;
        BoardColumn column = columns.findById(task.getColumnId()).orElse(null);
        if (column == null) return false;
        String name = column.getName().toLowerCase();
        return name.contains("done") || name.contains("complete") || name.contains("closed");
    }

    private AppUser resolveRecipient(Task task, Board board) {
        if (task.getAssignee() != null && !task.getAssignee().isBlank() && !"Unassigned".equalsIgnoreCase(task.getAssignee())) {
            return members.findByWorkspaceId(board.getWorkspaceId()).stream()
                    .map(member -> users.findById(member.getUserId()).orElse(null))
                    .filter(user -> user != null && user.getName().equalsIgnoreCase(task.getAssignee()))
                    .min(Comparator.comparing(AppUser::getId))
                    .orElseGet(() -> task.getCreatedBy() == null ? null : users.findById(task.getCreatedBy()).orElse(null));
        }
        return task.getCreatedBy() == null ? null : users.findById(task.getCreatedBy()).orElse(null);
    }

    private void sendEmail(AppUser recipient, Task task, LocalDate dueDate) {
        if (mailHost == null || mailHost.isBlank()) return;
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) return;
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(recipient.getEmail());
            mail.setSubject("[ForgeBoard] Reminder: task due tomorrow");
            mail.setText("Hi " + recipient.getName() + ",\n\nThis is a reminder that the task “" + task.getTitle()
                    + "” is due on " + dueDate + ".\n\nOpen ForgeBoard to review the task and update its progress.\n\nForgeBoard by ForgeSoft");
            sender.send(mail);
        } catch (Exception ignored) {
            // Keep the in-app reminder even if email delivery is temporarily unavailable.
        }
    }
}
