package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="task_comments")
public class TaskComment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; private Long taskId; private Long userId;
 private String authorName; @Column(length=4000) private String message; private Instant createdAt=Instant.now();
 public Long getId(){return id;} public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;} public Long getUserId(){return userId;} public void setUserId(Long v){userId=v;}
 public String getAuthorName(){return authorName;} public void setAuthorName(String v){authorName=v;} public String getMessage(){return message;} public void setMessage(String v){message=v;} public Instant getCreatedAt(){return createdAt;}
}
