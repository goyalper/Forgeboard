package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="boards")
public class Board {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private Long workspaceId; @Column(nullable=false) private String name;
 @Column(length=1200) private String description; private Instant createdAt=Instant.now(); private boolean archived=false;
 public Long getId(){return id;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
 public String getName(){return name;} public void setName(String v){name=v;} public String getDescription(){return description;} public void setDescription(String v){description=v;}
 public Instant getCreatedAt(){return createdAt;} public boolean isArchived(){return archived;} public void setArchived(boolean v){archived=v;}
}
