package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.domain.WorkspaceMember;
import in.forgesoft.forgeboard.repo.WorkspaceMemberRepository;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;

/** Gives every company a short code for its own sign-in page, and checks accounts against that page. */
@Service
public class CompanyCodes {
    private static final int MAX = 40;

    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;

    public CompanyCodes(WorkspaceRepository workspaces, WorkspaceMemberRepository members) {
        this.workspaces = workspaces;
        this.members = members;
    }

    /** Lower-case letters, digits and single hyphens; empty if nothing usable is left. */
    public static String normalize(String text) {
        if (text == null) return "";
        String code = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9]+", "-");
        if (code.length() > MAX) code = code.substring(0, MAX);
        return code.replaceAll("^-|-$", "");
    }

    public Optional<Workspace> find(String code) {
        return code.isEmpty() ? Optional.empty() : workspaces.findByCompanyCode(code);
    }

    /** Sets a free code based on the company's name. */
    public void assign(Workspace workspace) {
        String base = normalize(workspace.getName());
        if (base.length() < 3) base = "company";
        String code = base;
        for (int i = 2; workspaces.existsByCompanyCode(code); i++) code = base + "-" + i;
        workspace.setCompanyCode(code);
    }

    /** Companies created before codes existed, and seeded ones, get theirs at startup. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void assignMissing() {
        for (Workspace workspace : workspaces.findByCompanyCodeIsNull()) {
            assign(workspace);
            workspaces.saveAndFlush(workspace);
        }
    }

    @Transactional
    public String change(Workspace workspace, String wanted) {
        String code = normalize(wanted);
        if (code.length() < 3 || !code.equals(wanted.trim().toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use 3 to 40 letters, digits and single hyphens.");
        }
        if (code.equals(workspace.getCompanyCode())) return code;
        if (workspaces.existsByCompanyCode(code)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Another company already uses that code.");
        workspace.setCompanyCode(code);
        workspaces.save(workspace);
        return code;
    }

    /** Whether this account belongs on this sign-in screen. */
    public boolean allows(AppUser user, LoginTarget target) {
        if (target.mode() == null) return true;
        if (target.mode() == LoginMode.OWNER) return "PLATFORM_OWNER".equals(user.getPlatformRole());
        WorkspaceMember member = members.findFirstByUserIdOrderById(user.getId()).orElse(null);
        if (member == null || !target.mode().accepts(member.getRole())) return false;
        // Admins hand the code out, so they are the ones who can get in without knowing it.
        if (target.company().isEmpty()) return target.mode() == LoginMode.ADMIN;
        return find(target.company()).filter(w -> w.getId().equals(member.getWorkspaceId())).isPresent();
    }
}
