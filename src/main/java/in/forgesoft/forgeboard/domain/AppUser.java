package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
@Entity @Table(name="app_users", indexes=@Index(name="idx_user_email",columnList="email",unique=true))
public class AppUser implements UserDetails {
 /** Stored as the hash of Google-only accounts; no password ever matches it. */
 public static final String NO_PASSWORD="!";
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=120) private String name;
 @Column(nullable=false,unique=true,length=180) private String email;
 @Column(nullable=false) private String passwordHash;
 /** Google's permanent account id; null until Google is connected. */
 @Column(unique=true) private String googleSubject;
 @Column(nullable=false) private String platformRole="USER";
 private String avatarColor="#6856e8";
 private Instant createdAt=Instant.now(); private boolean enabled=true;
 @Column(length=120) private String jobTitle; @Column(length=40) private String phone; @Column(length=120) private String location; @Column(length=500) private String bio;
 /** Base32 authenticator secret; null while two-factor authentication is off. */
 @Column(length=64) private String totpSecret;
 /** Time step of the last accepted code, so a code cannot be used twice. */
 private Long lastTotpStep;
 /** SHA-256 hashes of the unused recovery codes, comma separated. */
 @Column(length=1000) private String recoveryCodes;
 /** Email categories this user turned off, comma separated; null means everything is on. */
 @Column(length=120) private String mutedEmails;
 public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
 public String getEmail(){return email;} public void setEmail(String v){email=v==null?null:v.trim().toLowerCase();}
 public void setPasswordHash(String v){passwordHash=v;} public String getPasswordHash(){return passwordHash;}
 public boolean hasPassword(){return !NO_PASSWORD.equals(passwordHash);}
 public String getGoogleSubject(){return googleSubject;} public void setGoogleSubject(String v){googleSubject=v;}
 public String getPlatformRole(){return platformRole;} public void setPlatformRole(String v){platformRole=v;}
 private String photoFile; public String getPhotoFile(){return photoFile;} public void setPhotoFile(String v){photoFile=v;}
 /** Changes with every new photo, so browsers can keep the old one cached. */
 public String getPhotoUrl(){return photoFile==null?"":"/api/photos/"+id+"?v="+photoFile.substring(0,8);}
 public String getAvatarColor(){return avatarColor;} public void setAvatarColor(String v){avatarColor=v;}
 public String getJobTitle(){return jobTitle;} public void setJobTitle(String v){jobTitle=v;}
 public String getPhone(){return phone;} public void setPhone(String v){phone=v;}
 public String getLocation(){return location;} public void setLocation(String v){location=v;}
 public String getBio(){return bio;} public void setBio(String v){bio=v;}
 public String getTotpSecret(){return totpSecret;} public void setTotpSecret(String v){totpSecret=v;} public boolean hasTwoFactor(){return totpSecret!=null;}
 public Long getLastTotpStep(){return lastTotpStep;} public void setLastTotpStep(Long v){lastTotpStep=v;}
 public String getRecoveryCodes(){return recoveryCodes;} public void setRecoveryCodes(String v){recoveryCodes=v;}
 public String getMutedEmails(){return mutedEmails;} public void setMutedEmails(String v){mutedEmails=v;}
 /** False once the password or two-factor setup differs, which ends sessions opened with the old ones. */
 public boolean sameCredentials(AppUser other){return Objects.equals(passwordHash,other.passwordHash)&&Objects.equals(totpSecret,other.totpSecret);}
 public Instant getCreatedAt(){return createdAt;} public void setEnabled(boolean v){enabled=v;}
 @Override public Collection<? extends GrantedAuthority> getAuthorities(){return List.of(new SimpleGrantedAuthority("ROLE_"+platformRole));}
 @Override public String getPassword(){return passwordHash;} @Override public String getUsername(){return email;}
 @Override public boolean isAccountNonExpired(){return true;} @Override public boolean isAccountNonLocked(){return true;}
 @Override public boolean isCredentialsNonExpired(){return true;} @Override public boolean isEnabled(){return enabled;}
}
