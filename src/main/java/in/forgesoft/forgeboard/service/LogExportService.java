package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.ActivityLog;
import in.forgesoft.forgeboard.domain.Board;
import in.forgesoft.forgeboard.domain.BoardColumn;
import in.forgesoft.forgeboard.domain.Task;
import in.forgesoft.forgeboard.domain.TaskChange;
import in.forgesoft.forgeboard.repo.ActivityLogRepository;
import in.forgesoft.forgeboard.repo.BoardRepository;
import in.forgesoft.forgeboard.repo.ColumnRepository;
import in.forgesoft.forgeboard.repo.TaskRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the downloadable CSV logs of the current workspace. An event with several changes gets one row per change. */
@Service
@Transactional(readOnly = true)
public class LogExportService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Comparator<Long> NULLS_LAST = Comparator.nullsLast(Comparator.naturalOrder());

    private final ActivityLogRepository logs;
    private final TaskRepository tasks;
    private final BoardRepository boards;
    private final ColumnRepository columns;
    private final TaskHistoryService history;
    private final WorkspaceService workspace;
    private final TaskAccess access;
    private final ZoneId zone;

    public LogExportService(ActivityLogRepository logs, TaskRepository tasks, BoardRepository boards,
                            ColumnRepository columns, TaskHistoryService history, WorkspaceService workspace, TaskAccess access,
                            @Value("${app.time-zone:Asia/Kolkata}") String timeZone) {
        this.logs = logs;
        this.access = access;
        this.tasks = tasks;
        this.boards = boards;
        this.columns = columns;
        this.history = history;
        this.workspace = workspace;
        this.zone = ZoneId.of(timeZone);
    }

    /** All events of each task together, oldest first. Both filters are optional. */
    public String byTask(Long boardId, Long taskId) {
        List<ActivityLog> events = (taskId != null ? history.eventsOf(taskId) : events(boardId)).stream()
                .filter(e -> e.getTaskId() != null)
                .sorted(Comparator.comparing(ActivityLog::getTaskId).thenComparing(ActivityLog::getId)).toList();
        Names names = new Names(events);
        StringBuilder csv = new StringBuilder();
        row(csv, "Board", "Task ID", "Task", "Time (" + zone + ")", "Person", "Action", "Group", "Description", "Field", "Old value", "New value");
        for (ActivityLog e : events) {
            for (TaskChange c : changesOf(e)) {
                row(csv, names.board(e.getBoardId()), e.getTaskId(), names.task(e.getTaskId()), time(e), e.getActorName(), e.getAction(),
                        names.column(e.getColumnId()), e.getDescription(), c.getField(), c.getOldValue(), c.getNewValue());
            }
        }
        return csv.toString();
    }

    private record ColumnEvent(Long columnId, String movement, ActivityLog event) {}

    /** All events of each group together. A move is listed under both groups: "Left" in one, "Entered" in the other. */
    public String byColumn(Long boardId) {
        List<ActivityLog> events = events(boardId).stream()
                .filter(e -> e.getTaskId() != null || e.getColumnId() != null).toList();
        Names names = new Names(events);
        List<ColumnEvent> entries = new ArrayList<>();
        for (ActivityLog e : events) {
            boolean moved = e.getFromColumnId() != null && !e.getFromColumnId().equals(e.getColumnId());
            boolean created = "TASK_CREATED".equals(e.getAction()) || "RECURRING_TASK_CREATED".equals(e.getAction());
            if (moved) entries.add(new ColumnEvent(e.getFromColumnId(), "Left", e));
            entries.add(new ColumnEvent(e.getColumnId(), moved || created && e.getColumnId() != null ? "Entered" : "", e));
        }
        entries.sort(Comparator.comparing((ColumnEvent x) -> x.event().getBoardId(), NULLS_LAST)
                .thenComparing(x -> names.columnPosition(x.columnId()))
                .thenComparing(ColumnEvent::columnId, NULLS_LAST)
                .thenComparing(x -> x.event().getId()));
        StringBuilder csv = new StringBuilder();
        row(csv, "Board", "Group", "Time (" + zone + ")", "Movement", "Task ID", "Task", "Person", "Action", "Description", "Field", "Old value", "New value");
        for (ColumnEvent x : entries) {
            ActivityLog e = x.event();
            for (TaskChange c : changesOf(e)) {
                row(csv, names.board(e.getBoardId()), x.columnId() == null ? "Not recorded" : names.column(x.columnId()), time(e), x.movement(),
                        e.getTaskId(), names.task(e.getTaskId()), e.getActorName(), e.getAction(), e.getDescription(),
                        c.getField(), c.getOldValue(), c.getNewValue());
            }
        }
        return csv.toString();
    }

    private List<ActivityLog> events(Long boardId) {
        if (boardId != null) workspace.requireBoard(boardId);
        Long workspaceId = workspace.currentWorkspace().getId();
        List<ActivityLog> events = boardId == null ? logs.findByWorkspaceIdOrderByIdAsc(workspaceId)
                : logs.findByWorkspaceIdAndBoardIdOrderByIdAsc(workspaceId, boardId);
        return access.readableHistory().map(ids -> events.stream().filter(e -> e.getTaskId() == null || ids.contains(e.getTaskId())).toList()).orElse(events);
    }

    private static List<TaskChange> changesOf(ActivityLog event) {
        return event.getChanges().isEmpty() ? List.of(new TaskChange("", null, null)) : event.getChanges();
    }

    private String time(ActivityLog event) {
        return TIME.format(event.getCreatedAt().atZone(zone));
    }

    /** Current names, falling back to the last logged name for tasks and groups that were deleted. */
    private class Names {
        private final Map<Long, String> boardNames;
        private final Map<Long, BoardColumn> liveColumns;
        private final Map<Long, String> loggedColumns = new HashMap<>();
        private final Map<Long, String> taskTitles = new HashMap<>();

        Names(List<ActivityLog> events) {
            boardNames = boards.findAllById(ids(events, ActivityLog::getBoardId)).stream()
                    .collect(Collectors.toMap(Board::getId, Board::getName));
            List<Long> columnIds = new ArrayList<>(ids(events, ActivityLog::getColumnId));
            columnIds.addAll(ids(events, ActivityLog::getFromColumnId));
            liveColumns = columns.findAllById(columnIds).stream().distinct()
                    .collect(Collectors.toMap(BoardColumn::getId, Function.identity(), (a, b) -> a));
            for (ActivityLog e : events) {
                if (e.getColumnId() != null && e.getColumnName() != null) loggedColumns.put(e.getColumnId(), e.getColumnName());
                String title = TaskHistoryService.newTitle(e);
                if (e.getTaskId() != null && title != null) taskTitles.put(e.getTaskId(), title);
            }
            tasks.findAllById(ids(events, ActivityLog::getTaskId)).forEach((Task t) -> taskTitles.put(t.getId(), t.getTitle()));
        }

        private List<Long> ids(List<ActivityLog> events, Function<ActivityLog, Long> id) {
            return events.stream().map(id).filter(Objects::nonNull).distinct().toList();
        }

        String board(Long id) { return id == null ? "" : boardNames.getOrDefault(id, "Deleted board #" + id); }

        String task(Long id) { return id == null ? "" : taskTitles.getOrDefault(id, "Deleted task #" + id); }

        String column(Long id) {
            if (id == null) return "";
            BoardColumn live = liveColumns.get(id);
            return live != null ? live.getName() : loggedColumns.getOrDefault(id, "Group #" + id) + " (deleted)";
        }

        int columnPosition(Long id) {
            BoardColumn live = id == null ? null : liveColumns.get(id);
            return live == null ? Integer.MAX_VALUE : live.getPosition();
        }
    }

    private static void row(StringBuilder csv, Object... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) csv.append(',');
            String value = Objects.toString(cells[i], "");
            // Spreadsheets run cells that start with these characters as formulas; the quote makes them plain text.
            if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) value = "'" + value;
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }
}
