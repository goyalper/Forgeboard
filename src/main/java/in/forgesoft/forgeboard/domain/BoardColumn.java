package in.forgesoft.forgeboard.domain;
import com.fasterxml.jackson.annotation.JsonIgnore; import jakarta.persistence.*; import java.util.ArrayList; import java.util.List;
import org.hibernate.annotations.Fetch; import org.hibernate.annotations.FetchMode;
@Entity @Table(name="board_columns")
public class BoardColumn {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private Long boardId; @Column(nullable=false) private String name; private int position;
 /** Subtasks a task receives when it enters this group, in order. */
 @ElementCollection(fetch=FetchType.EAGER) @Fetch(FetchMode.SUBSELECT) @OrderColumn(name="position")
 @CollectionTable(name="board_column_subtasks",joinColumns=@JoinColumn(name="column_id")) @Column(name="text",nullable=false)
 private List<String> defaultSubtasks=new ArrayList<>();
 public Long getId(){return id;} public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
 /** True when tasks here count as done; filled in only when a board's groups are listed. */
 @Transient @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) private Boolean finished;
 public Boolean getFinished(){return finished;} public void setFinished(Boolean v){finished=v;}
 /** One of two ways a group counts as done; ask ColumnRepository.isDone for the full answer. */
 @JsonIgnore public boolean hasDoneName(){String n=name.toLowerCase(java.util.Locale.ROOT);return n.contains("done")||n.contains("complete")||n.contains("closed");}
 public String getName(){return name;} public void setName(String v){name=v;} public int getPosition(){return position;} public void setPosition(int v){position=v;}
 public List<String> getDefaultSubtasks(){return defaultSubtasks;} public void setDefaultSubtasks(List<String> v){defaultSubtasks=new ArrayList<>(v);}
}
