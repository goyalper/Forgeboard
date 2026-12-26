package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
@Entity @Table(name="task_checklist_items")
public class TaskChecklistItem {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; private Long taskId; private String text; private boolean completed; private int position;
 public Long getId(){return id;} public Long getTaskId(){return taskId;} public void setTaskId(Long v){taskId=v;} public String getText(){return text;} public void setText(String v){text=v;} public boolean isCompleted(){return completed;} public void setCompleted(boolean v){completed=v;} public int getPosition(){return position;} public void setPosition(int v){position=v;}
}
