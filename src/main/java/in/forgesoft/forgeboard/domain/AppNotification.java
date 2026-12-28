package in.forgesoft.forgeboard.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "app_notifications", uniqueConstraints = @UniqueConstraint(
        name = "uk_notification_task_user_type", columnNames = {"task_id", "user_id", "notification_type"}),
        indexes = @Index(name = "idx_notification_user_created", columnList = "user_id, created_at"))
public class AppNotification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long workspaceId;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(name = "task_id") private Long taskId;
    @Column(name = "notification_type", nullable = false, length = 32) private String type;
    @Column(nullable = false, length = 180) private String title;
    @Column(nullable = false, length = 1000) private String message;
    @Column(name = "is_read", nullable = false) private boolean read = false;
    @Column(nullable = false) private Instant createdAt = Instant.now();
    public Long getId(){return id;}
    public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
    public Long getUserId(){return userId;} public void setUserId(Long v){userId=v;}
    public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;}
    public String getType(){return type;} public void setType(String v){type=v;}
    public String getTitle(){return title;} public void setTitle(String v){title=v;}
    public String getMessage(){return message;} public void setMessage(String v){message=v;}
    public boolean isRead(){return read;} public void setRead(boolean v){read=v;}
    public Instant getCreatedAt(){return createdAt;} public void setCreatedAt(Instant v){createdAt=v;}
}
