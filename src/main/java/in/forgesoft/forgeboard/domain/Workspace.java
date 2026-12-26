package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.LocalDateTime;
@Entity @Table(name="workspaces")
public class Workspace {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private String name;
 @Column(nullable=false) private Long ownerId;
 @Column(nullable=false) private LocalDateTime trialStartedAt=LocalDateTime.now();
 @Column(nullable=false) private LocalDateTime trialEndsAt=LocalDateTime.now().plusDays(30);
 @Column(nullable=false) private String subscriptionStatus="TRIAL";
 @Column(nullable=false) private String planKey="TRIAL";
 private LocalDateTime paidThrough;
 public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
 public Long getOwnerId(){return ownerId;} public void setOwnerId(Long v){ownerId=v;}
 public LocalDateTime getTrialStartedAt(){return trialStartedAt;} public LocalDateTime getTrialEndsAt(){return trialEndsAt;}
 public String getSubscriptionStatus(){return subscriptionStatus;} public void setSubscriptionStatus(String v){subscriptionStatus=v;}
 public String getPlanKey(){return planKey;} public void setPlanKey(String v){planKey=v;}
 public LocalDateTime getPaidThrough(){return paidThrough;} public void setPaidThrough(LocalDateTime v){paidThrough=v;}
 public boolean hasAccess(){return ("ACTIVE".equals(subscriptionStatus)&&paidThrough!=null&&paidThrough.isAfter(LocalDateTime.now()))||("TRIAL".equals(subscriptionStatus)&&trialEndsAt.isAfter(LocalDateTime.now()));}
}
