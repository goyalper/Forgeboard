package in.forgesoft.forgeboard.service;
import in.forgesoft.forgeboard.domain.*; import in.forgesoft.forgeboard.repo.*;
import org.springframework.security.core.context.SecurityContextHolder; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(readOnly=true)
public class WorkspaceService {
 private final AppUserRepository users; private final WorkspaceMemberRepository members; private final WorkspaceRepository workspaces; private final BoardRepository boards;
 public WorkspaceService(AppUserRepository u,WorkspaceMemberRepository m,WorkspaceRepository w,BoardRepository b){users=u;members=m;workspaces=w;boards=b;}
 public AppUser currentUser(){var a=SecurityContextHolder.getContext().getAuthentication(); if(a==null||!a.isAuthenticated()) throw new IllegalStateException("Please sign in again."); return users.findByEmailIgnoreCase(a.getName()).orElseThrow(()->new IllegalStateException("Account not found."));}
 public Workspace currentWorkspace(){AppUser u=currentUser(); WorkspaceMember m=members.findFirstByUserIdOrderById(u.getId()).orElseThrow(()->new IllegalStateException("No workspace is linked to this account.")); return workspaces.findById(m.getWorkspaceId()).orElseThrow();}
 public WorkspaceMember currentMembership(){AppUser u=currentUser();return members.findFirstByUserIdOrderById(u.getId()).orElseThrow();}
 public void requireAdmin(){String role=currentMembership().getRole(); if(!"OWNER".equals(role)&&!"ADMIN".equals(role)) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"Workspace admin permission required.");}
 public void requirePlatformOwner(){if(!"PLATFORM_OWNER".equals(currentUser().getPlatformRole()))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);}
 public void requireWritable(){Workspace w=currentWorkspace(); if(!w.hasAccess()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.PAYMENT_REQUIRED,endedMessage(w));}
 private static String endedMessage(Workspace w){if(!"ACTIVE".equals(w.getSubscriptionStatus())&&!w.onTrial())return "Your plan is paused. Choose a plan to continue editing.";return (w.onTrial()?"Your trial":"Your plan")+" ended on "+w.validUntil().format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy",java.util.Locale.ENGLISH))+". Choose a plan to continue editing.";}
 public Board requireBoard(Long id){Board b=boards.findById(id).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Board not found.")); if(!b.getWorkspaceId().equals(currentWorkspace().getId())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Board not found."); return b;}
 public TaskScope taskScope(Long boardId){Board b=requireBoard(boardId);return new TaskScope(b.getWorkspaceId(),b.getId());}
 public record TaskScope(Long workspaceId,Long boardId){}
}
