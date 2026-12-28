package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
/** What a company may do on each plan. The application owner edits these. Trials follow the edits; purchases keep a copy, see PlanTerms. */
@Entity @Table(name="plans")
public class Plan {
 public static final String TRIAL="TRIAL";
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 /** Stored on workspaces and payments, so it never changes. */
 @Column(nullable=false,unique=true,length=60) private String planKey;
 @Column(nullable=false,length=60) private String name;
 @Column(nullable=false,length=300) private String description="";
 @Column(nullable=false) private long pricePaise;
 /** Null means no limit. */
 private Integer maxPeople; private Integer maxBoards;
 /** Whether these roles may create, change and delete boards and groups. Tech admins always can. */
 @Column(nullable=false) private boolean managersSetUpBoards=true; @Column(nullable=false) private boolean employeesSetUpBoards=true;
 @Column(nullable=false) private boolean onSale;
 public Long getId(){return id;} public String getPlanKey(){return planKey;} public void setPlanKey(String v){planKey=v;}
 public String getName(){return name;} public void setName(String v){name=v;} public String getDescription(){return description;} public void setDescription(String v){description=v;}
 public long getPricePaise(){return pricePaise;} public void setPricePaise(long v){pricePaise=v;}
 public Integer getMaxPeople(){return maxPeople;} public void setMaxPeople(Integer v){maxPeople=v;} public Integer getMaxBoards(){return maxBoards;} public void setMaxBoards(Integer v){maxBoards=v;}
 public boolean isManagersSetUpBoards(){return managersSetUpBoards;} public void setManagersSetUpBoards(boolean v){managersSetUpBoards=v;}
 public boolean isEmployeesSetUpBoards(){return employeesSetUpBoards;} public void setEmployeesSetUpBoards(boolean v){employeesSetUpBoards=v;}
 public boolean isOnSale(){return onSale;} public void setOnSale(boolean v){onSale=v;}
}
