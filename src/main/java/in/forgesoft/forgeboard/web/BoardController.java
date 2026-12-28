package in.forgesoft.forgeboard.web;
import in.forgesoft.forgeboard.domain.*; import in.forgesoft.forgeboard.repo.*; import in.forgesoft.forgeboard.service.*;
import org.springframework.stereotype.Controller; import org.springframework.ui.Model; import org.springframework.web.bind.annotation.GetMapping;
@Controller public class BoardController {
 private final BoardRepository boards; private final WorkspaceService workspace;
 public BoardController(BoardRepository b,WorkspaceService w){boards=b;workspace=w;}
 @GetMapping("/") public String home(Model model){Workspace w=workspace.currentWorkspace();AppUser u=workspace.currentUser();model.addAttribute("workspace",w);model.addAttribute("user",u);model.addAttribute("boards",boards.findByWorkspaceIdAndArchivedFalseOrderById(w.getId()));model.addAttribute("isPlatformOwner","PLATFORM_OWNER".equals(u.getPlatformRole()));model.addAttribute("mode",LoginMode.forRole(workspace.currentMembership().getRole()));return "index";}
}
