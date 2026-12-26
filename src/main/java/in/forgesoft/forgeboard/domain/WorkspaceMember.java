package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="workspace_members",uniqueConstraints=@UniqueConstraint(columnNames={"workspace_id","user_id"}))
public class WorkspaceMember {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="workspace_id",nullable=false) private Long workspaceId; @Column(name="user_id",nullable=false) private Long userId;
 @Column(nullable=false) private String role="MEMBER"; private Instant joinedAt=Instant.now();
 public Long getId(){return id;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
 public Long getUserId(){return userId;} public void setUserId(Long v){userId=v;} public String getRole(){return role;} public void setRole(String v){role=v;}
 public Instant getJoinedAt(){return joinedAt;}
}
