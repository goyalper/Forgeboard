package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.*;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates accounts with their own workspace, and connects Google identities to them. */
@Service
public class AccountService {
    private static final String[] DEFAULT_COLUMNS = {"To do", "In progress", "Review", "Done"};

    private final AppUserRepository users;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final BoardRepository boards;
    private final ColumnRepository columns;
    private final ActivityNotifier notifier;
    private final CompanyCodes codes;

    public AccountService(AppUserRepository users, WorkspaceRepository workspaces, WorkspaceMemberRepository members,
                          BoardRepository boards, ColumnRepository columns, ActivityNotifier notifier, CompanyCodes codes) {
        this.users = users;
        this.workspaces = workspaces;
        this.members = members;
        this.boards = boards;
        this.columns = columns;
        this.notifier = notifier;
        this.codes = codes;
    }

    /** Saves a new user as the owner of a new workspace with a starter board. */
    @Transactional
    public AppUser createWithWorkspace(AppUser newUser, String workspaceName) {
        AppUser user = users.save(newUser);
        Workspace workspace = new Workspace();
        workspace.setName(workspaceName);
        workspace.setOwnerId(user.getId());
        codes.assign(workspace);
        workspace = workspaces.save(workspace);
        WorkspaceMember member = new WorkspaceMember();
        member.setWorkspaceId(workspace.getId());
        member.setUserId(user.getId());
        member.setRole("OWNER");
        members.save(member);
        Board board = new Board();
        board.setWorkspaceId(workspace.getId());
        board.setName("My first board");
        board.setDescription("Your team workspace starts here.");
        board = boards.save(board);
        for (int i = 0; i < DEFAULT_COLUMNS.length; i++) {
            BoardColumn column = new BoardColumn();
            column.setBoardId(board.getId());
            column.setName(DEFAULT_COLUMNS[i]);
            column.setPosition(i);
            columns.save(column);
        }
        notifier.welcome(user, workspaceName);
        return user;
    }

    /**
     * Finds or creates the account for a Google identity whose email Google has verified.
     *
     * @throws GoogleLinkRequiredException if an account with this email exists but is not connected yet
     */
    @Transactional
    public AppUser googleAccount(String subject, String email, String name) {
        AppUser connected = users.findByGoogleSubject(subject).orElse(null);
        if (connected != null) return connected;
        // Sign-up does not verify email ownership, so whoever registered this address may not be its owner.
        // Connecting it here could put the real owner into an account somebody else can also open.
        if (users.existsByEmailIgnoreCase(email)) throw new GoogleLinkRequiredException(subject, email);

        String displayName = name == null || name.isBlank() ? email.substring(0, email.indexOf('@')) : name.trim();
        if (displayName.length() > 120) displayName = displayName.substring(0, 120);
        AppUser user = new AppUser();
        user.setName(displayName);
        user.setEmail(email);
        user.setPasswordHash(AppUser.NO_PASSWORD);
        user.setGoogleSubject(subject);
        return createWithWorkspace(user, displayName + "'s workspace");
    }

    /** Whether signing in with this Google identity would have to create a new account. */
    public boolean isNewToGoogle(String subject, String email) {
        return users.findByGoogleSubject(subject).isEmpty() && !users.existsByEmailIgnoreCase(email);
    }

    /** Connects Google to an account that was just opened with its password, if the emails match. */
    @Transactional
    public boolean connectGoogle(Long userId, String subject, String email) {
        AppUser user = users.findById(userId).orElseThrow();
        if (subject.equals(user.getGoogleSubject())) return true;
        if (!user.getEmail().equalsIgnoreCase(email) || user.getGoogleSubject() != null
                || users.findByGoogleSubject(subject).isPresent()) return false;
        user.setGoogleSubject(subject);
        users.save(user);
        notifier.security(user, "Google sign-in connected", "You can now sign in to ForgeBoard with your Google account.");
        return true;
    }
}
