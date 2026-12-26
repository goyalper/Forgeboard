package in.forgesoft.forgeboard.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "activity_logs", indexes = {
        @Index(name = "idx_activity_workspace_created", columnList = "workspace_id, created_at"),
        @Index(name = "idx_activity_workspace_task", columnList = "workspace_id, task_id")
})
public class ActivityLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long workspaceId;
    private Long boardId;
    private Long taskId;
    /** Group the event happened in; fromColumnId is set only when a task changed groups. */
    private Long columnId;
    private Long fromColumnId;
    private String columnName;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false, length = 140) private String actorName;
    @Column(name = "event_action", nullable = false, length = 40) private String action;
    @Column(nullable = false, length = 1000) private String description;
    @Column(nullable = false) private Instant createdAt = Instant.now();
    @ElementCollection(fetch = FetchType.EAGER) @Fetch(FetchMode.SUBSELECT) @OrderColumn(name = "position")
    @CollectionTable(name = "activity_log_changes", joinColumns = @JoinColumn(name = "activity_log_id"))
    private List<TaskChange> changes = new ArrayList<>();

    public Long getId(){return id;}
    public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
    public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
    public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;}
    public Long getColumnId(){return columnId;} public void setColumnId(Long v){columnId=v;}
    public Long getFromColumnId(){return fromColumnId;} public void setFromColumnId(Long v){fromColumnId=v;}
    public String getColumnName(){return columnName;} public void setColumnName(String v){columnName=v;}
    public Long getActorId(){return actorId;} public void setActorId(Long v){actorId=v;}
    public String getActorName(){return actorName;} public void setActorName(String v){actorName=v;}
    public String getAction(){return action;} public void setAction(String v){action=v;}
    public String getDescription(){return description;} public void setDescription(String v){description=v;}
    public Instant getCreatedAt(){return createdAt;}
    public List<TaskChange> getChanges(){return changes;} public void setChanges(List<TaskChange> v){changes=new ArrayList<>(v);}
}
