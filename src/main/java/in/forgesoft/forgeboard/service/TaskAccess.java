package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Who may see a task, who may change it, and whom it can be given to.
 * A task without assignees is a general task that everyone in the company sees. Otherwise it is seen by its assignees,
 * their manager, the manager who created it, and the company's tech admins.
 */
@Service
@Transactional(readOnly = true)
public class TaskAccess {
    private static final int LABEL_MAX = 255;

    private final WorkspaceService current;
    private final WorkspaceMemberRepository members;
    private final AppUserRepository users;
    private final BoardRepository boards;
    private final TaskRepository tasks;
    private final ActivityLogRepository logs;

    public TaskAccess(WorkspaceService current, WorkspaceMemberRepository members, AppUserRepository users,
                      BoardRepository boards, TaskRepository tasks, ActivityLogRepository logs) {
        this.current = current;
        this.members = members;
        this.users = users;
        this.boards = boards;
        this.tasks = tasks;
        this.logs = logs;
    }

    /** @param people the person and, for a manager, everyone in their department */
    public record Viewer(Long userId, Long workspaceId, String role, Set<Long> people) {
        public boolean admin() { return "OWNER".equals(role) || "ADMIN".equals(role); }

        public boolean manager() { return "MANAGER".equals(role); }

        public boolean sees(Task task) {
            if (admin() || task.isGeneral()) return true;
            return !Collections.disjoint(task.getAssigneeIds(), people) || manager() && userId.equals(task.getCreatedBy());
        }

        /** Admins can give work to anyone in the company, managers to themselves and their department. */
        public boolean assigns(Long person) { return admin() || manager() && people.contains(person); }
    }

    public Viewer viewer() {
        return viewer(current.currentMembership());
    }

    public Viewer viewer(WorkspaceMember member) {
        Set<Long> people = new HashSet<>(Set.of(member.getUserId()));
        if ("MANAGER".equals(member.getRole())) {
            members.findByWorkspaceIdAndManagerId(member.getWorkspaceId(), member.getUserId()).forEach(m -> people.add(m.getUserId()));
        }
        return new Viewer(member.getUserId(), member.getWorkspaceId(), member.getRole(), people);
    }

    public List<Task> visible(List<Task> all) {
        Viewer viewer = viewer();
        return all.stream().filter(viewer::sees).toList();
    }

    /** A task this person can't see looks exactly like one that doesn't exist. */
    public Task require(Long id) {
        Task task = tasks.findById(id).orElseThrow(TaskAccess::notFound);
        requireVisible(task);
        return task;
    }

    public void requireVisible(Task task) {
        current.requireBoard(task.getBoardId());
        if (!viewer().sees(task)) throw notFound();
    }

    /** Creating, editing and deleting tasks; employees only do the work. */
    public void requireTaskManager() {
        if ("MEMBER".equals(current.currentMembership().getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Managers create and edit tasks. You can move them, tick subtasks, comment and add files.");
        }
    }

    /**
     * Tasks whose history this person may read; empty means every task. Who a deleted task belonged to is no longer
     * known, so besides tech admins only the person who deleted it can still read about it.
     */
    public Optional<Set<Long>> readableHistory() {
        Viewer viewer = viewer();
        if (viewer.admin()) return Optional.empty();
        List<Long> ids = boards.findByWorkspaceIdAndArchivedFalseOrderById(viewer.workspaceId()).stream().map(Board::getId).toList();
        Set<Long> readable = tasks.findByBoardIdInOrderById(ids).stream().filter(viewer::sees).map(Task::getId).collect(Collectors.toSet());
        logs.findByWorkspaceIdAndActorIdAndAction(viewer.workspaceId(), viewer.userId(), "TASK_DELETED").forEach(e -> readable.add(e.getTaskId()));
        return Optional.of(readable);
    }

    // ---- Assignees

    /** Applies "assigneeIds" (or "assignee", one person's name) from a request, if it is there. */
    public void applyAssignees(Task task, Map<String, Object> body) {
        Set<Long> wanted = requested(body);
        if (wanted == null || wanted.equals(task.getAssigneeIds())) return;
        Viewer viewer = viewer();
        Set<Long> inCompany = members.findByWorkspaceId(viewer.workspaceId()).stream().map(WorkspaceMember::getUserId).collect(Collectors.toSet());
        Set<Long> before = task.getAssigneeIds();
        for (Long id : wanted) {
            if (before.contains(id)) continue;
            if (!inCompany.contains(id)) throw bad("Choose people from your company.");
            if (!viewer.assigns(id)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only assign tasks to yourself and your department.");
        }
        for (Long id : before) {
            if (!wanted.contains(id) && inCompany.contains(id) && !viewer.assigns(id)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a tech admin or their own manager can take that person off this task.");
            }
        }
        assign(task, wanted);
    }

    private Set<Long> requested(Map<String, Object> body) {
        if (body.get("assigneeIds") instanceof List<?> list) {
            Set<Long> ids = new HashSet<>();
            for (Object id : list) {
                try {
                    ids.add(Long.valueOf(String.valueOf(id)));
                } catch (NumberFormatException e) {
                    throw bad("Choose people from your company.");
                }
            }
            return ids;
        }
        if (body.get("assignee") == null) return null;
        String name = String.valueOf(body.get("assignee"));
        if (Task.isNobody(name)) return Set.of();
        List<Long> found = named(current.currentWorkspace().getId(), name);
        if (found.size() != 1) throw bad(found.isEmpty() ? "Nobody in your company has that name." : "More than one person has that name.");
        return Set.copyOf(found);
    }

    private List<Long> named(Long workspaceId, String name) {
        return users.findAllById(members.findByWorkspaceId(workspaceId).stream().map(WorkspaceMember::getUserId).toList()).stream()
                .filter(u -> u.getName().trim().equalsIgnoreCase(name.trim())).map(AppUser::getId).toList();
    }

    public void assign(Task task, Collection<Long> people) {
        Set<Long> ids = Set.copyOf(people);
        task.getAssigneeIds().retainAll(ids);
        task.getAssigneeIds().addAll(ids);
        task.setAssignee(label(ids));
    }

    /** Everyone's name in one line, for lists, emails and the history. */
    private String label(Set<Long> ids) {
        if (ids.isEmpty()) return Task.NOBODY;
        List<String> names = users.findAllById(ids).stream().map(AppUser::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        String label = String.join(", ", names);
        for (int shown = names.size() - 1; label.length() > LABEL_MAX && shown > 0; shown--) {
            label = String.join(", ", names.subList(0, shown)) + " and " + (names.size() - shown) + " more";
        }
        return label;
    }

    /** Call after changing someone's name. */
    @Transactional
    public void renamed(Long userId) {
        for (Task task : tasks.assignedTo(userId)) task.setAssignee(label(task.getAssigneeIds()));
    }

    /** Tasks from before people were linked by account only have a name; those get their links once, at startup. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void linkNamedAssignees() {
        for (Task task : tasks.withUnlinkedAssignee()) {
            boards.findById(task.getBoardId()).ifPresent(board -> {
                List<Long> found = named(board.getWorkspaceId(), task.getAssignee());
                if (!found.isEmpty()) assign(task, found);
            });
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
