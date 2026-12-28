package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="workspace_members",uniqueConstraints=@UniqueConstraint(columnNames={"workspace_id","user_id"}))
public class WorkspaceMember {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="workspace_id",nullable=false) private Long workspaceId; @Column(name="user_id",nullable=false) private Long userId;
 @Column(nullable=false) private String role="MEMBER"; private Instant joinedAt=Instant.now();
 public Long getId(){return id;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
 public Long getUserId(){return userId;} public void setUserId(Long v){userId=v;} public String getRole(){return role;} public void setRole(String v){role=v;}
 /** An employee's manager, by user id; it decides their department. */
 private Long managerId;
 /** A manager's name for their department. */
 @Column(length=80) private String department;
 /** Whether this employee may add, change and delete groups; their manager decides. */
 private Boolean manageGroups;
 public Long getManagerId(){return managerId;} public void setManagerId(Long v){managerId=v;} public String getDepartment(){return department;} public void setDepartment(String v){department=v;}
 public boolean managesGroups(){return Boolean.TRUE.equals(manageGroups);} public void setManageGroups(boolean v){manageGroups=v;}
 public Instant getJoinedAt(){return joinedAt;}
}
