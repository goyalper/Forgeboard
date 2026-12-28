package in.forgesoft.forgeboard.config;
import in.forgesoft.forgeboard.repo.AppUserRepository; import org.springframework.context.annotation.*; import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.beans.factory.ObjectProvider; import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.core.userdetails.*; import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder; import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain; import org.springframework.security.web.authentication.AnonymousAuthenticationFilter; import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint; import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler; import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
@Configuration
public class SecurityConfig {
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
 @Bean UserDetailsService userDetailsService(AppUserRepository users){return username->users.findByEmailIgnoreCase(username).orElseThrow(()->new UsernameNotFoundException("Account not found"));}
 @Bean SecurityFilterChain filterChain(HttpSecurity http,AppUserRepository users,GoogleLogin google,ObjectProvider<ClientRegistrationRepository> googleClient)throws Exception{
  CookieCsrfTokenRepository csrf=CookieCsrfTokenRepository.withHttpOnlyFalse(); csrf.setHeaderName("X-XSRF-TOKEN");
  LoginUrlAuthenticationEntryPoint loginPage=new LoginUrlAuthenticationEntryPoint("/login");
  if(googleClient.getIfAvailable()!=null)http.oauth2Login(o->o.loginPage("/login").userInfoEndpoint(u->u.oidcUserService(google::loadUser)).successHandler(google::onGoogleSuccess).failureHandler(google::onGoogleFailure));
  return http.addFilterBefore(new RevokedSessionFilter(users),AnonymousAuthenticationFilter.class)
   // API callers need a real 401; redirecting them would return the login page as a 200.
   .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->{if(req.getRequestURI().startsWith(req.getContextPath()+"/api/")){res.setStatus(401);res.setContentType("application/json");res.getWriter().write("{\"error\":\"Please sign in again.\"}");}else loginPage.commence(req,res,ex);}))
   .authorizeHttpRequests(a->a.requestMatchers("/css/**","/js/**","/images/**","/login","/login/verify","/register","/api/health","/logo/*").permitAll().anyRequest().authenticated())
   .csrf(c->c.csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()).ignoringRequestMatchers("/ws", "/ws/**"))
   .formLogin(f->f.loginPage("/login").successHandler(google::onPasswordSuccess).failureHandler(google::onPasswordFailure).permitAll())
   .logout(l->l.logoutSuccessUrl("/login?logout").invalidateHttpSession(true).deleteCookies("JSESSIONID","XSRF-TOKEN")).build();
 }
}
