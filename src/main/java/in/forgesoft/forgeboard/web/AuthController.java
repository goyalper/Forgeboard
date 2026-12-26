package in.forgesoft.forgeboard.web;
import in.forgesoft.forgeboard.domain.*; import in.forgesoft.forgeboard.repo.*; import in.forgesoft.forgeboard.service.*;
import jakarta.servlet.http.*; import org.springframework.security.core.annotation.AuthenticationPrincipal; import org.springframework.web.server.ResponseStatusException; import org.springframework.beans.factory.ObjectProvider; import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository; import org.springframework.security.crypto.password.PasswordEncoder; import org.springframework.stereotype.Controller; import org.springframework.transaction.annotation.Transactional; import org.springframework.ui.Model; import org.springframework.web.bind.annotation.*;
@Controller
public class AuthController {
 private final AppUserRepository users; private final AccountService accounts; private final PasswordEncoder encoder; private final SignInService signIn; private final TwoFactorService twoFactor; private final ActivityNotifier notifier; private final boolean googleEnabled;
 public AuthController(AppUserRepository u,AccountService a,PasswordEncoder e,SignInService s,TwoFactorService t,ActivityNotifier n,ObjectProvider<ClientRegistrationRepository> googleClient){users=u;accounts=a;encoder=e;signIn=s;twoFactor=t;notifier=n;googleEnabled=googleClient.getIfAvailable()!=null;}
 @ModelAttribute("googleEnabled") public boolean googleEnabled(){return googleEnabled;}
 @GetMapping("/login") public String login(@AuthenticationPrincipal AppUser signedIn){return signedIn==null?"login":"redirect:/";}
 @GetMapping("/register") public String register(@AuthenticationPrincipal AppUser signedIn){return signedIn==null?"register":"redirect:/";}
 @GetMapping("/login/verify") public String verify(HttpServletRequest request){return signIn.awaitingCode(request.getSession(false)).isPresent()?"verify":"redirect:/login";}
 @PostMapping("/login/verify") public String verifyCode(@RequestParam String code,HttpServletRequest request,HttpServletResponse response,Model model){
  AppUser user=signIn.awaitingCode(request.getSession(false)).orElse(null);
  if(user==null)return "redirect:/login?expired";
  TwoFactorService.Result result;
  try{result=twoFactor.use(user.getId(),code);}catch(ResponseStatusException locked){model.addAttribute("error",locked.getReason());response.setStatus(429);return "verify";}
  if(result==TwoFactorService.Result.REJECTED){model.addAttribute("error","That code isn't valid. Enter the newest code from your app, or an unused recovery code.");return "verify";}
  // Reloaded because using the code changed the stored account.
  user=users.findById(user.getId()).orElseThrow();
  if(result==TwoFactorService.Result.RECOVERY_CODE)notifier.security(user,"A recovery code was used","Someone signed in to your account with a recovery code. "+twoFactor.recoveryCodesLeft(user)+" codes are left.");
  return "redirect:"+signIn.secondFactorPassed(user,request,response);
 }
 @PostMapping("/register") @Transactional public String createAccount(@RequestParam String name,@RequestParam String email,@RequestParam String password,@RequestParam String workspace,Model model){
  name=name.trim();email=email.trim().toLowerCase();workspace=workspace.trim();
  if(name.length()<2||email.length()<5||password.length()<10||workspace.length()<2){model.addAttribute("error","Enter your name, a valid email, a workspace name, and a password with at least 10 characters.");return "register";}
  if(users.existsByEmailIgnoreCase(email)){model.addAttribute("error","An account with that email already exists.");return "register";}
  AppUser u=new AppUser();u.setName(name);u.setEmail(email);u.setPasswordHash(encoder.encode(password));accounts.createWithWorkspace(u,workspace);
  return "redirect:/login?registered";
 }
}
