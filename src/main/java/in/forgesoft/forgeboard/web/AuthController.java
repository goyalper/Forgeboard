package in.forgesoft.forgeboard.web;
import in.forgesoft.forgeboard.domain.*; import in.forgesoft.forgeboard.repo.*;
import jakarta.servlet.http.HttpServletRequest; import org.springframework.security.crypto.password.PasswordEncoder; import org.springframework.stereotype.Controller; import org.springframework.transaction.annotation.Transactional; import org.springframework.ui.Model; import org.springframework.web.bind.annotation.*;
@Controller
public class AuthController {
 private final AppUserRepository users; private final WorkspaceRepository workspaces; private final WorkspaceMemberRepository members; private final BoardRepository boards; private final ColumnRepository columns; private final PasswordEncoder encoder;
 public AuthController(AppUserRepository u,WorkspaceRepository w,WorkspaceMemberRepository m,BoardRepository b,ColumnRepository c,PasswordEncoder e){users=u;workspaces=w;members=m;boards=b;columns=c;encoder=e;}
 @GetMapping("/login") public String login(){return "login";}
 @GetMapping("/register") public String register(){return "register";}
 @PostMapping("/register") @Transactional public String createAccount(@RequestParam String name,@RequestParam String email,@RequestParam String password,@RequestParam String workspace,Model model){
  name=name.trim();email=email.trim().toLowerCase();workspace=workspace.trim();
  if(name.length()<2||email.length()<5||password.length()<10||workspace.length()<2){model.addAttribute("error","Enter your name, a valid email, a workspace name, and a password with at least 10 characters.");return "register";}
  if(users.existsByEmailIgnoreCase(email)){model.addAttribute("error","An account with that email already exists.");return "register";}
  AppUser u=new AppUser();u.setName(name);u.setEmail(email);u.setPasswordHash(encoder.encode(password));u=users.save(u);
  Workspace w=new Workspace();w.setName(workspace);w.setOwnerId(u.getId());w=workspaces.save(w);
  WorkspaceMember m=new WorkspaceMember();m.setWorkspaceId(w.getId());m.setUserId(u.getId());m.setRole("OWNER");members.save(m);
  Board b=new Board();b.setWorkspaceId(w.getId());b.setName("My first board");b.setDescription("Your team workspace starts here.");b=boards.save(b);
  String[] defaults={"To do","In progress","Review","Done"};for(int i=0;i<defaults.length;i++){BoardColumn c=new BoardColumn();c.setBoardId(b.getId());c.setName(defaults[i]);c.setPosition(i);columns.save(c);}
  return "redirect:/login?registered";
 }
}
