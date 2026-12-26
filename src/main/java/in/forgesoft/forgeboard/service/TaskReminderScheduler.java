package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.BoardColumn;
import in.forgesoft.forgeboard.domain.Task;
import in.forgesoft.forgeboard.repo.ColumnRepository;
import in.forgesoft.forgeboard.repo.TaskRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;

@Service
public class TaskReminderScheduler {
    private final TaskRepository tasks;
    private final ColumnRepository columns;
    private final ActivityNotifier notifier;
    private final ZoneId zoneId;

    public TaskReminderScheduler(TaskRepository tasks, ColumnRepository columns, ActivityNotifier notifier,
                                 @Value("${app.time-zone:Asia/Kolkata}") String timeZone) {
        this.tasks = tasks;
        this.columns = columns;
        this.notifier = notifier;
        this.zoneId = ZoneId.of(timeZone);
    }

    // Check hourly so tasks created or changed after the morning check still get a one-day-ahead reminder.
    @Scheduled(cron = "0 0 * * * *", zone = "${app.time-zone:Asia/Kolkata}")
    public void sendTomorrowDueReminders() {
        LocalDate tomorrow = LocalDate.now(zoneId).plusDays(1);
        for (Task task : tasks.findByReminderEnabledTrueAndDueDate(tomorrow)) {
            boolean done = task.getColumnId() != null && columns.findById(task.getColumnId()).filter(BoardColumn::isDone).isPresent();
            if (!done) notifier.dueTomorrow(task);
        }
    }
}
