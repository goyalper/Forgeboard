package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** The company's people. Tech admins manage everyone; a manager manages the employees of their own department. */
@Service
public class PeopleService {
    private static final Set<String> ROLES = Set.of("ADMIN", "MANAGER", "MEMBER");

    private final WorkspaceService current;
    private final WorkspaceMemberRepository members;
    private final AppUserRepository users;
    private final TaskRepository tasks;
    private final TaskAccess access;
    private final ActivityRecorder activity;
    private final PlanService plans;
    private final PasswordEncoder encoder;
    private final ActivityNotifier notifier;

    public PeopleService(WorkspaceService current, WorkspaceMemberRepository members, AppUserRepository users, TaskRepository tasks,
                         TaskAccess access, ActivityRecorder activity, PlanService plans, PasswordEncoder encoder, ActivityNotifier notifier) {
        this.current = current;
        this.members = members;
        this.users = users;
        this.tasks = tasks;
        this.access = access;
        this.activity = activity;
        this.plans = plans;
        this.encoder = encoder;
        this.notifier = notifier;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        TaskAccess.Viewer viewer = access.viewer();
        List<WorkspaceMember> all = members.findByWorkspaceId(viewer.workspaceId());
        Map<Long, WorkspaceMember> byUser = all.stream().collect(Collectors.toMap(WorkspaceMember::getUserId, m -> m));
        Map<Long, AppUser> people = users.findAllById(byUser.keySet()).stream().collect(Collectors.toMap(AppUser::getId, u -> u));
        return all.stream().map(m -> {
            AppUser u = people.get(m.getUserId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("name", u.getName());
            row.put("email", u.getEmail());
            row.put("role", m.getRole());
            row.put("joinedAt", m.getJoinedAt());
            row.put("jobTitle", blank(u.getJobTitle()));
            row.put("avatarColor", blank(u.getAvatarColor()));
            row.put("photo", u.getPhotoUrl());
            WorkspaceMember head = "MANAGER".equals(m.getRole()) ? m : byUser.get(m.getManagerId());
            row.put("department", head == null ? "" : head.getDepartment() == null ? people.get(head.getUserId()).getName() + "’s team" : head.getDepartment());
            row.put("managerId", m.getManagerId());
            row.put("manageGroups", m.managesGroups());
            boolean manages = manages(viewer, m);
            row.put("canManage", manages);
            row.put("canAssign", viewer.assigns(u.getId()));
            if (manages) {
                row.put("phone", blank(u.getPhone()));
                row.put("location", blank(u.getLocation()));
                row.put("departmentName", blank(m.getDepartment()));
            }
            return row;
        }).toList();
    }

    @Transactional
    public Map<String, Object> add(Map<String, Object> body) {
        current.requireWritable();
        TaskAccess.Viewer viewer = access.viewer();
        String role = role(body);
        if (!viewer.admin() && !(viewer.manager() && "MEMBER".equals(role))) {
            throw forbidden(viewer.manager() ? "Managers can only add employees to their own department." : "Only tech admins and managers can add people.");
        }
        String name = text(body, "name", 120), email = text(body, "email", 180).toLowerCase(Locale.ROOT);
        String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
        if (name.length() < 2 || !email.contains("@") || password.length() < 10) {
            throw bad("Enter a name, valid email, and password of at least 10 characters.");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email already has an account. Multi-workspace invitations are not enabled in this MVP.");
        }
        plans.requireRoomForPerson();
        AppUser user = new AppUser();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(encoder.encode(password));
        details(user, body);
        user = users.save(user);
        WorkspaceMember member = new WorkspaceMember();
        member.setWorkspaceId(viewer.workspaceId());
        member.setUserId(user.getId());
        member.setRole(role);
        if (viewer.manager()) member.setManagerId(viewer.userId());
        else place(member, body);
        delegate(member, body);
        members.save(member);
        notifier.addedToWorkspace(user, current.currentWorkspace(), role, current.currentUser());
        return Map.of("id", user.getId(), "name", name, "email", email, "role", role);
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body) {
        current.requireWritable();
        TaskAccess.Viewer viewer = access.viewer();
        WorkspaceMember member = requireManaged(viewer, id);
        if (body.containsKey("role") || body.containsKey("managerId") || body.containsKey("department")) {
            if (!viewer.admin()) throw forbidden("Only a tech admin can change roles and departments.");
            if (body.containsKey("role")) changeRole(member, role(body));
            place(member, body);
        }
        delegate(member, body);
        members.save(member);
        AppUser user = users.findById(id).orElseThrow();
        if (body.get("name") != null) {
            String name = text(body, "name", 120);
            if (name.length() < 2) throw bad("Enter the person's name.");
            user.setName(name);
        }
        details(user, body);
        users.save(user);
        if (body.get("name") != null) access.renamed(id);
        return Map.of("userId", id, "role", member.getRole());
    }

    /** The person's tasks go to their manager, or to whoever removes them, so none turns into a general task. */
    @Transactional
    public void remove(Long id) {
        current.requireWritable();
        TaskAccess.Viewer viewer = access.viewer();
        if (id.equals(viewer.userId())) throw bad("You cannot remove the workspace owner or yourself.");
        WorkspaceMember member = requireManaged(viewer, id);
        Long heir = member.getManagerId() == null ? viewer.userId() : member.getManagerId();
        for (Task task : tasks.assignedTo(id)) {
            String before = task.getAssignee();
            Set<Long> people = new HashSet<>(task.getAssigneeIds());
            people.remove(id);
            if (people.isEmpty()) people.add(heir);
            access.assign(task, people);
            activity.record(task.getBoardId(), task.getId(), "TASK_UPDATED", "updated assignee on “" + task.getTitle() + "”",
                    List.of(new TaskChange("Assignee", before, task.getAssignee())), task.getColumnId(), null);
        }
        dissolve(member);
        members.delete(member);
    }

    private static boolean manages(TaskAccess.Viewer viewer, WorkspaceMember member) {
        if ("OWNER".equals(member.getRole())) return false;
        return viewer.admin() || viewer.manager() && "MEMBER".equals(member.getRole()) && viewer.userId().equals(member.getManagerId());
    }

    private WorkspaceMember requireManaged(TaskAccess.Viewer viewer, Long userId) {
        WorkspaceMember member = members.findByWorkspaceIdAndUserId(viewer.workspaceId(), userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Person not found."));
        if (!viewer.admin() && !viewer.manager()) throw forbidden("Only tech admins and managers can manage people.");
        if ("OWNER".equals(member.getRole()) && viewer.admin()) throw bad("The company owner can only be changed from their own profile.");
        if (!manages(viewer, member)) throw forbidden("You can only manage the people in your department.");
        return member;
    }

    private void changeRole(WorkspaceMember member, String role) {
        if (role.equals(member.getRole())) return;
        dissolve(member);
        member.setRole(role);
        member.setManagerId(null);
        member.setDepartment(null);
        member.setManageGroups(false);
    }

    /** Someone who stops being a manager leaves their employees without a department until an admin places them. */
    private void dissolve(WorkspaceMember member) {
        for (WorkspaceMember employee : members.findByWorkspaceIdAndManagerId(member.getWorkspaceId(), member.getUserId())) {
            employee.setManagerId(null);
            employee.setManageGroups(false);
        }
    }

    /** Employees belong to a manager; managers name their department. */
    private void place(WorkspaceMember member, Map<String, Object> body) {
        if ("MANAGER".equals(member.getRole()) && body.containsKey("department")) {
            String name = text(body, "department", 80);
            member.setDepartment(name.isEmpty() ? null : name);
        }
        if (!"MEMBER".equals(member.getRole()) || !body.containsKey("managerId")) return;
        String wanted = text(body, "managerId", 20);
        Long manager = null;
        if (!wanted.isEmpty()) {
            manager = wanted.matches("\\d{1,18}") ? Long.valueOf(wanted) : -1L;
            if (members.findByWorkspaceIdAndUserId(member.getWorkspaceId(), manager).filter(m -> "MANAGER".equals(m.getRole())).isEmpty()) {
                throw bad("Choose one of your company's managers.");
            }
        }
        if (Objects.equals(manager, member.getManagerId())) return;
        member.setManagerId(manager);
        // The right to change groups was given by the previous manager.
        member.setManageGroups(false);
    }

    private void delegate(WorkspaceMember member, Map<String, Object> body) {
        if (!(body.get("manageGroups") instanceof Boolean wanted) || !"MEMBER".equals(member.getRole())) return;
        if (wanted && !member.managesGroups() && !plans.employeesMayManageGroups()) {
            throw forbidden("Your company's plan doesn't let employees manage groups.");
        }
        member.setManageGroups(wanted);
    }

    private static void details(AppUser user, Map<String, Object> body) {
        Map<String, Consumer<String>> fields = Map.of("jobTitle", user::setJobTitle, "location", user::setLocation);
        fields.forEach((key, set) -> { if (body.containsKey(key)) set.accept(text(body, key, 120)); });
        if (body.containsKey("phone")) user.setPhone(text(body, "phone", 40));
    }

    private static String role(Map<String, Object> body) {
        String role = body.get("role") == null ? "MEMBER" : String.valueOf(body.get("role")).toUpperCase(Locale.ROOT);
        if (!ROLES.contains(role)) throw bad("Invalid role.");
        return role;
    }

    private static String text(Map<String, Object> body, String key, int max) {
        String value = body.get(key) == null ? "" : String.valueOf(body.get(key)).trim();
        if (value.length() > max) throw bad("Keep this to " + max + " characters or fewer.");
        return value;
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException forbidden(String message) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
    }
}
