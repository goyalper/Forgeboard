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
 /** The purchased plan, frozen until paidThrough. */
 @Embedded private PlanTerms terms; private Long orderId;
 /** A plan bought while the current one is still valid. It takes over at paidThrough and ends at nextPaidThrough. */
 @Embedded @AttributeOverrides({@AttributeOverride(name="name",column=@Column(name="next_plan_name",length=60)),@AttributeOverride(name="maxPeople",column=@Column(name="next_max_people")),@AttributeOverride(name="maxBoards",column=@Column(name="next_max_boards")),
  @AttributeOverride(name="managersSetUpBoards",column=@Column(name="next_managers_set_up_boards")),@AttributeOverride(name="employeesSetUpBoards",column=@Column(name="next_employees_set_up_boards"))}) private PlanTerms nextTerms;
 @Column(length=60) private String nextPlanKey; private LocalDateTime nextPaidThrough; private Long nextOrderId;
 /** Identifies the company on the sign-in page; null only until startup fills it in. */
 @Column(unique=true,length=60) private String companyCode;
 public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
 private String logoFile; public String getLogoFile(){return logoFile;} public void setLogoFile(String v){logoFile=v;}
 public String getLogoUrl(){return logoFile==null?"":"/logo/"+companyCode+"?v="+logoFile.substring(0,8);}
 @Embedded private CompanyDetails details; public CompanyDetails getDetails(){return details==null?CompanyDetails.NONE:details;} public void setDetails(CompanyDetails v){details=v;}
 public String getCompanyCode(){return companyCode;} public void setCompanyCode(String v){companyCode=v;}
 public Long getOwnerId(){return ownerId;} public void setOwnerId(Long v){ownerId=v;}
 public LocalDateTime getTrialStartedAt(){return trialStartedAt;} public LocalDateTime getTrialEndsAt(){return trialEndsAt;}
 public String getSubscriptionStatus(){return subscriptionStatus;} public void setSubscriptionStatus(String v){subscriptionStatus=v;}
 public String getPlanKey(){return nextStarted()?nextPlanKey:planKey;} public void setPlanKey(String v){planKey=v;}
 public LocalDateTime getPaidThrough(){return nextStarted()?nextPaidThrough:paidThrough;} public void setPaidThrough(LocalDateTime v){paidThrough=v;}
 private boolean nextStarted(){return nextPaidThrough!=null&&!paidThrough.isAfter(LocalDateTime.now());}
 public boolean onTrial(){return "TRIAL".equals(subscriptionStatus);}
 public PlanTerms getTerms(){return nextStarted()?nextTerms:terms;} public void setTerms(PlanTerms v){terms=v;}
 /** When the current trial or purchased plan ends; null if nothing was ever bought. */
 public LocalDateTime validUntil(){return onTrial()?trialEndsAt:getPaidThrough();}
 /** The name of the plan that is paid for but has not started, or null. */
 public String upcomingPlan(){return nextPaidThrough==null||nextStarted()?null:nextTerms.name();}
 public LocalDateTime upcomingUntil(){return upcomingPlan()==null?null:nextPaidThrough;}
 /** Starts a paid month now, or after the current plan if that is still valid, so nobody loses days or terms they paid for. */
 public void buy(String key,PlanTerms bought,Long order){
  LocalDateTime now=LocalDateTime.now();
  if(nextStarted())startNext(nextPaidThrough);
  if("ACTIVE".equals(subscriptionStatus)&&paidThrough!=null&&paidThrough.isAfter(now)){
   nextPaidThrough=(nextPaidThrough==null?paidThrough:nextPaidThrough).plusMonths(1);nextPlanKey=key;nextTerms=bought;nextOrderId=order;return;
  }
  planKey=key;terms=bought;orderId=order;paidThrough=now.plusMonths(1);subscriptionStatus="ACTIVE";clearNext();
 }
 /** Puts the company on a plan at once, until this moment. A plan already bought for later still follows, for as long as it was bought. */
 public void assign(String key,PlanTerms given,LocalDateTime until,Long order){
  if(nextStarted())startNext(nextPaidThrough);
  if(nextPaidThrough!=null)nextPaidThrough=until.plusMonths(Math.max(1,java.time.temporal.ChronoUnit.MONTHS.between(paidThrough,nextPaidThrough)));
  planKey=key;terms=given;orderId=order;paidThrough=until;subscriptionStatus="ACTIVE";
 }
 /** Takes back what this order paid for. */
 public void refund(Long order){
  if(nextStarted())startNext(nextPaidThrough);
  if(order.equals(nextOrderId)){clearNext();return;}
  if(orderId!=null&&!orderId.equals(order))return;
  if(nextPaidThrough!=null)startNext(LocalDateTime.now().plusMonths(1));else subscriptionStatus="SUSPENDED";
 }
 private void startNext(LocalDateTime until){planKey=nextPlanKey;terms=nextTerms;orderId=nextOrderId;paidThrough=until;clearNext();}
 private void clearNext(){nextPlanKey=null;nextTerms=null;nextOrderId=null;nextPaidThrough=null;}
 public boolean hasAccess(){return ("ACTIVE".equals(subscriptionStatus)&&getPaidThrough()!=null&&getPaidThrough().isAfter(LocalDateTime.now()))||("TRIAL".equals(subscriptionStatus)&&trialEndsAt.isAfter(LocalDateTime.now()));}
}
