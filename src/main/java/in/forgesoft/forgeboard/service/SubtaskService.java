package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.BoardColumn;
import in.forgesoft.forgeboard.domain.Task;
import in.forgesoft.forgeboard.domain.TaskChecklistItem;
import in.forgesoft.forgeboard.repo.ColumnRepository;
import in.forgesoft.forgeboard.repo.TaskChecklistRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Subtasks are a task's checklist items. A group can hold default subtasks that tasks receive on entering it. */
@Service
public class SubtaskService {
    private static final int MAX_TEXT = 255;
    private static final int MAX_DEFAULTS = 50;

    private final ColumnRepository columns;
    private final TaskChecklistRepository checklist;

    public SubtaskService(ColumnRepository columns, TaskChecklistRepository checklist) {
        this.columns = columns;
        this.checklist = checklist;
    }

    /**
     * Copies the default subtasks of the task's current group onto the task and returns the ones added.
     * A group gives each default to a task once, so a task that returns keeps its ticks, renames and removals.
     * A default is also skipped while the task has an unticked subtask with the same text.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> addDefaults(Task task) {
        BoardColumn column = task.getColumnId() == null ? null : columns.findById(task.getColumnId()).orElse(null);
        if (column == null || column.getDefaultSubtasks().isEmpty()) return List.of();
        List<TaskChecklistItem> items = checklist.findByTaskIdOrderByPosition(task.getId());
        Set<String> open = new HashSet<>();
        items.stream().filter(item -> !item.isCompleted()).forEach(item -> open.add(key(item.getText())));
        int position = nextPosition(items);
        List<String> added = new ArrayList<>();
        for (String text : column.getDefaultSubtasks()) {
            boolean firstTime = task.getGivenSubtasks().add(column.getId() + ":" + key(text));
            if (!firstTime || open.contains(key(text))) continue;
            TaskChecklistItem item = new TaskChecklistItem();
            item.setTaskId(task.getId());
            item.setText(text);
            item.setPosition(position++);
            checklist.save(item);
            added.add(text);
        }
        return added;
    }

    /** Validates a list sent by the client. Blank lines and repeated entries are dropped. */
    public static List<String> cleanDefaults(Object value) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> list)) throw badRequest("Default subtasks must be a list.");
        Map<String, String> unique = new LinkedHashMap<>();
        for (Object entry : list) {
            if (entry == null || String.valueOf(entry).isBlank()) continue;
            String text = cleanText(entry);
            unique.putIfAbsent(key(text), text);
        }
        if (unique.size() > MAX_DEFAULTS) throw badRequest("A group can have at most " + MAX_DEFAULTS + " default subtasks.");
        return List.copyOf(unique.values());
    }

    public static String cleanText(Object value) {
        String text = value == null ? "" : String.valueOf(value).trim();
        if (text.isEmpty() || text.length() > MAX_TEXT) throw badRequest("A subtask must be between 1 and " + MAX_TEXT + " characters.");
        return text;
    }

    public static int nextPosition(List<TaskChecklistItem> items) {
        return items.stream().mapToInt(TaskChecklistItem::getPosition).max().orElse(-1) + 1;
    }

    private static String key(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
