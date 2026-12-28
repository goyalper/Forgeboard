package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.ActivityLog;
import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.domain.TaskChange;
import in.forgesoft.forgeboard.repo.ActivityLogRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** Writes the activity log in the name of the signed-in person. */
@Service
public class ActivityRecorder {
    private final ActivityLogRepository logs;
    private final WorkspaceService current;
    private final TaskHistoryService history;

    public ActivityRecorder(ActivityLogRepository logs, WorkspaceService current, TaskHistoryService history) {
        this.logs = logs;
        this.current = current;
        this.history = history;
    }

    public void record(Long boardId, Long taskId, String action, String description, List<TaskChange> changes, Long columnId, Long fromColumnId) {
        AppUser actor = current.currentUser();
        ActivityLog log = new ActivityLog();
        log.setWorkspaceId(current.currentWorkspace().getId());
        log.setBoardId(boardId);
        log.setTaskId(taskId);
        log.setActorId(actor.getId());
        log.setActorName(actor.getName());
        log.setAction(action);
        log.setDescription(description);
        log.setChanges(changes);
        log.setColumnId(columnId);
        log.setColumnName(history.groupName(columnId));
        if (!Objects.equals(columnId, fromColumnId)) log.setFromColumnId(fromColumnId);
        logs.save(log);
    }
}
