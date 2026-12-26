package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="task_attachments")
public class TaskAttachment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; private Long taskId; private Long workspaceId; private Long uploadedBy;
 private String originalName; private String storedName; private String contentType; private long size; private Instant uploadedAt=Instant.now();
 public Long getId(){return id;} public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;} public Long getUploadedBy(){return uploadedBy;} public void setUploadedBy(Long v){uploadedBy=v;}
 public String getOriginalName(){return originalName;} public void setOriginalName(String v){originalName=v;} public String getStoredName(){return storedName;} public void setStoredName(String v){storedName=v;} public String getContentType(){return contentType;} public void setContentType(String v){contentType=v;} public long getSize(){return size;} public void setSize(long v){size=v;} public Instant getUploadedAt(){return uploadedAt;}
}
