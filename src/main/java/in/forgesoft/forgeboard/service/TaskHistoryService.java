package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.ActivityLog;
import in.forgesoft.forgeboard.domain.BoardColumn;
import in.forgesoft.forgeboard.domain.Task;
import in.forgesoft.forgeboard.domain.TaskChange;
import in.forgesoft.forgeboard.repo.ActivityLogRepository;
import in.forgesoft.forgeboard.repo.ColumnRepository;
import in.forgesoft.forgeboard.repo.TaskRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Works out what changed on a task, and rebuilds a task's lifecycle from its activity log. */
@Service
@Transactional(readOnly = true)
public class TaskHistoryService {
    private static final String GROUP = "Group";
    private static final String TITLE = "Title";

    private final TaskRepository tasks;
    private final ColumnRepository columns;
    private final ActivityLogRepository logs;
    private final WorkspaceService workspace;
    private final TaskAccess access;

    public TaskHistoryService(TaskRepository tasks, ColumnRepository columns,
                              ActivityLogRepository logs, WorkspaceService workspace, TaskAccess access) {
        this.access = access;
        this.tasks = tasks;
        this.columns = columns;
        this.logs = logs;
        this.workspace = workspace;
    }

    /** Time spent in one group. {@code leftAt} is null while the task is still there. */
    public record Stage(String group, Instant enteredAt, Instant leftAt, long seconds) {}

    /**
     * @param stagesComplete false when group tracking started after the task was created,
     *                       so the time before the first stage is unknown
     */
    public record Lifecycle(Long taskId, String title, boolean deleted, Instant createdAt, Instant completedAt,
                            String currentGroup, boolean stagesComplete, List<Stage> stages, List<ActivityLog> events) {}

    /** Display values of every tracked field. Take one before and one after an edit, then {@link #diff}. */
    public Map<String, String> snapshot(Task task) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(TITLE, task.getTitle());
        values.put("Description", task.getDescription());
        values.put("Priority", task.getPriority());
        values.put("Assignee", task.getAssignee());
        values.put("Due date", Objects.toString(task.getDueDate(), null));
        values.put("Labels", task.getLabels());
        values.put(GROUP, groupName(task.getColumnId()));
        values.put("Repeat", repeatLabel(task));
        values.put("Reminder", task.isReminderEnabled() ? "On" : "Off");
        values.replaceAll((field, value) -> value == null || value.isBlank() ? null : value);
        return values;
    }

    public List<TaskChange> diff(Map<String, String> before, Map<String, String> after) {
        return after.entrySet().stream()
                .filter(entry -> !Objects.equals(before.get(entry.getKey()), entry.getValue()))
                .map(entry -> new TaskChange(entry.getKey(), before.get(entry.getKey()), entry.getValue()))
                .toList();
    }

    public List<TaskChange> groupChange(Long fromColumnId, Long toColumnId) {
        return List.of(new TaskChange(GROUP, groupName(fromColumnId), groupName(toColumnId)));
    }

    public String groupName(Long columnId) {
        return columnId == null ? null : columns.findById(columnId).map(BoardColumn::getName).orElse(null);
    }

    /** The title an event gave its task, or null if it did not set one. */
    static String newTitle(ActivityLog event) {
        return event.getChanges().stream().filter(c -> TITLE.equals(c.getField())).map(TaskChange::getNewValue).findFirst().orElse(null);
    }

    /** History stays readable after a task is deleted, but only inside the workspace that owned it. */
    public List<ActivityLog> eventsOf(Long taskId) {
        Task task = tasks.findById(taskId).orElse(null);
        if (task != null) access.requireVisible(task);
        List<ActivityLog> events = logs.findByWorkspaceIdAndTaskIdOrderByIdAsc(workspace.currentWorkspace().getId(), taskId);
        if (task == null && (events.isEmpty() || access.readableHistory().filter(ids -> !ids.contains(taskId)).isPresent())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
        }
        return events;
    }

    public Lifecycle lifecycle(Long taskId) {
        List<ActivityLog> events = eventsOf(taskId);
        Task task = tasks.findById(taskId).orElse(null);

        Instant deletedAt = events.stream().filter(e -> "TASK_DELETED".equals(e.getAction()))
                .map(ActivityLog::getCreatedAt).reduce((a, b) -> b).orElse(null);
        List<Stage> stages = stages(events, deletedAt, task == null);
        boolean complete = !events.isEmpty() && isCreation(events.get(0)) && groupChangeIn(events.get(0)) != null;
        Instant createdAt = task != null ? task.getCreatedAt()
                : isCreation(events.get(0)) ? events.get(0).getCreatedAt() : null;
        Stage last = stages.isEmpty() ? null : stages.get(stages.size() - 1);
        String title = task != null ? task.getTitle()
                : events.stream().map(TaskHistoryService::newTitle).filter(Objects::nonNull).reduce((a, b) -> b).orElse(null);
        String currentGroup = task == null ? null : groupName(task.getColumnId());
        // A deleted task no longer has a group, so only the recorded name can tell.
        boolean done = last != null && (task != null ? columns.isDone(task.getColumnId()) : isDoneGroup(last.group()));
        Instant completedAt = done ? last.enteredAt() : null;
        return new Lifecycle(taskId, title, task == null, createdAt, completedAt, currentGroup, complete, stages, events);
    }

    private List<Stage> stages(List<ActivityLog> events, Instant deletedAt, boolean deleted) {
        List<Stage> stages = new ArrayList<>();
        String group = null;
        Instant entered = null;
        for (ActivityLog event : events) {
            TaskChange change = groupChangeIn(event);
            if (change == null) continue;
            if (entered != null) stages.add(stage(group, entered, event.getCreatedAt()));
            group = change.getNewValue();
            entered = event.getCreatedAt();
        }
        if (entered == null) return stages;
        // Deleting a whole board leaves no per-task delete event, so the last duration is unknown: report zero.
        if (deleted) stages.add(stage(group, entered, deletedAt == null ? entered : deletedAt));
        else stages.add(new Stage(group, entered, null, seconds(entered, Instant.now())));
        return stages;
    }

    private static Stage stage(String group, Instant from, Instant to) {
        return new Stage(group, from, to, seconds(from, to));
    }

    private static long seconds(Instant from, Instant to) {
        return Math.max(0, Duration.between(from, to).toSeconds());
    }

    private static TaskChange groupChangeIn(ActivityLog event) {
        return event.getChanges().stream().filter(c -> GROUP.equals(c.getField())).findFirst().orElse(null);
    }

    private static boolean isCreation(ActivityLog event) {
        return "TASK_CREATED".equals(event.getAction()) || "RECURRING_TASK_CREATED".equals(event.getAction());
    }

    private static boolean isDoneGroup(String name) {
        if (name == null) return false;
        String value = name.toLowerCase(Locale.ROOT);
        return value.contains("done") || value.contains("complete") || value.contains("closed");
    }

    private static String repeatLabel(Task task) {
        String type = task.getRecurrenceType();
        if ("NONE".equals(type)) return null;
        int every = task.getRecurrenceInterval() == null ? 1 : task.getRecurrenceInterval();
        String label = type.charAt(0) + type.substring(1).toLowerCase(Locale.ROOT);
        if (every > 1) label += ", every " + every;
        if (task.getRecurrenceEndDate() != null) label += ", until " + task.getRecurrenceEndDate();
        return label;
    }
}
