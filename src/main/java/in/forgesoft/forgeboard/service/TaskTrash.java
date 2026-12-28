package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Deleted tasks stay hidden for a week with their comments, subtasks and files, so deleting can be undone. */
@Service
public class TaskTrash {
    private static final Duration KEEP = Duration.ofDays(7);

    private final TaskRepository tasks;
    private final ColumnRepository columns;
    private final TaskCommentRepository comments;
    private final TaskChecklistRepository checklist;
    private final TaskAttachmentRepository files;
    private final PrivateFileStorage storage;
    private final WorkspaceService current;
    private final TaskAccess access;

    public TaskTrash(TaskRepository tasks, ColumnRepository columns, TaskCommentRepository comments, TaskChecklistRepository checklist,
                     TaskAttachmentRepository files, PrivateFileStorage storage, WorkspaceService current, TaskAccess access) {
        this.tasks = tasks;
        this.columns = columns;
        this.comments = comments;
        this.checklist = checklist;
        this.files = files;
        this.storage = storage;
        this.current = current;
        this.access = access;
    }

    /** Only the person who deleted a task, or a tech admin, can bring it back. */
    @Transactional
    public Task restore(Long id) {
        Long board = tasks.boardOfDeleted(id).orElseThrow(TaskTrash::gone);
        try {
            current.requireBoard(board);
        } catch (ResponseStatusException e) {
            throw gone();
        }
        if (access.readableHistory().filter(ids -> !ids.contains(id)).isPresent()) throw gone();
        tasks.undelete(id);
        Task task = tasks.findById(id).orElseThrow(TaskTrash::gone);
        List<BoardColumn> groups = columns.findByBoardIdOrderByPosition(board);
        if (groups.stream().noneMatch(c -> c.getId().equals(task.getColumnId()))) {
            task.setColumnId(groups.isEmpty() ? null : groups.get(0).getId());
        }
        task.touch();
        return task;
    }

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void empty() {
        tasks.deletedBefore(Instant.now().minus(KEEP)).forEach(this::purge);
    }

    /** Call before deleting a board: its tasks go for good, including the ones already deleted. */
    @Transactional
    public void purgeBoard(Long boardId) {
        tasks.allIdsOnBoard(boardId).forEach(this::purge);
    }

    private void purge(Long id) {
        comments.deleteAll(comments.findByTaskIdOrderByCreatedAtAsc(id));
        checklist.deleteAll(checklist.findByTaskIdOrderByPosition(id));
        List<TaskAttachment> attached = files.findByTaskIdOrderByUploadedAtDesc(id);
        attached.forEach(file -> storage.delete(file.getStoredName()));
        files.deleteAll(attached);
        tasks.purgeSubtaskKeys(id);
        tasks.purgeAssignees(id);
        tasks.purge(id);
    }

    private static ResponseStatusException gone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This task can no longer be brought back.");
    }
}
