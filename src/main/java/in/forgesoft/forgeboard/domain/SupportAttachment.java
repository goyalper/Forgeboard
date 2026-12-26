package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="support_attachments")
public class SupportAttachment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; private Long ticketId; private Long workspaceId; private String originalName; private String storedName; private String contentType; private long size; private Instant uploadedAt=Instant.now();
 public Long getId(){return id;} public Long getTicketId(){return ticketId;} public void setTicketId(Long v){ticketId=v;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;} public String getOriginalName(){return originalName;} public void setOriginalName(String v){originalName=v;} public String getStoredName(){return storedName;} public void setStoredName(String v){storedName=v;} public String getContentType(){return contentType;} public void setContentType(String v){contentType=v;} public long getSize(){return size;} public void setSize(long v){size=v;} public Instant getUploadedAt(){return uploadedAt;}
}
