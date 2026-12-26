package in.forgesoft.forgeboard.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "activity_logs", indexes = {
        @Index(name = "idx_activity_workspace_created", columnList = "workspace_id, created_at")
})
public class ActivityLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long workspaceId;
    private Long boardId;
    private Long taskId;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false, length = 140) private String actorName;
    @Column(name = "event_action", nullable = false, length = 40) private String action;
    @Column(nullable = false, length = 1000) private String description;
    @Column(nullable = false) private Instant createdAt = Instant.now();

    public Long getId(){return id;}
    public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
    public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
    public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;}
    public Long getActorId(){return actorId;} public void setActorId(Long v){actorId=v;}
    public String getActorName(){return actorName;} public void setActorName(String v){actorName=v;}
    public String getAction(){return action;} public void setAction(String v){action=v;}
    public String getDescription(){return description;} public void setDescription(String v){description=v;}
    public Instant getCreatedAt(){return createdAt;}
}
