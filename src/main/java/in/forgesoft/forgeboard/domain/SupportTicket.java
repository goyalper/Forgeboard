package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="support_tickets")
public class SupportTicket {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; private Long workspaceId; private Long userId;
 @Column(nullable=false) private String subject; private String category; @Column(length=6000) private String message;
 @Column(nullable=false) private String status="OPEN"; private Instant createdAt=Instant.now();
 public Long getId(){return id;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;} public Long getUserId(){return userId;} public void setUserId(Long v){userId=v;}
 public String getSubject(){return subject;} public void setSubject(String v){subject=v;} public String getCategory(){return category;} public void setCategory(String v){category=v;} public String getMessage(){return message;} public void setMessage(String v){message=v;} public String getStatus(){return status;} public void setStatus(String v){status=v;} public Instant getCreatedAt(){return createdAt;}
}
