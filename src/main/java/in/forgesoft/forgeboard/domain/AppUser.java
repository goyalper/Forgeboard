package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
@Entity @Table(name="app_users", indexes=@Index(name="idx_user_email",columnList="email",unique=true))
public class AppUser implements UserDetails {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=120) private String name;
 @Column(nullable=false,unique=true,length=180) private String email;
 @Column(nullable=false) private String passwordHash;
 @Column(nullable=false) private String platformRole="USER";
 private String avatarColor="#6856e8";
 private Instant createdAt=Instant.now(); private boolean enabled=true;
 public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
 public String getEmail(){return email;} public void setEmail(String v){email=v==null?null:v.trim().toLowerCase();}
 public void setPasswordHash(String v){passwordHash=v;} public String getPasswordHash(){return passwordHash;}
 public String getPlatformRole(){return platformRole;} public void setPlatformRole(String v){platformRole=v;}
 public String getAvatarColor(){return avatarColor;} public void setAvatarColor(String v){avatarColor=v;}
 public Instant getCreatedAt(){return createdAt;} public void setEnabled(boolean v){enabled=v;}
 @Override public Collection<? extends GrantedAuthority> getAuthorities(){return List.of(new SimpleGrantedAuthority("ROLE_"+platformRole));}
 @Override public String getPassword(){return passwordHash;} @Override public String getUsername(){return email;}
 @Override public boolean isAccountNonExpired(){return true;} @Override public boolean isAccountNonLocked(){return true;}
 @Override public boolean isCredentialsNonExpired(){return true;} @Override public boolean isEnabled(){return enabled;}
}
