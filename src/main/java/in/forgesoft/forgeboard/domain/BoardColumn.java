package in.forgesoft.forgeboard.domain;
import com.fasterxml.jackson.annotation.JsonIgnore; import jakarta.persistence.*;
@Entity @Table(name="board_columns")
public class BoardColumn {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private Long boardId; @Column(nullable=false) private String name; private int position;
 public Long getId(){return id;} public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
 /** Groups have no status field; the name decides whether their tasks count as finished. */
 @JsonIgnore public boolean isDone(){String n=name.toLowerCase(java.util.Locale.ROOT);return n.contains("done")||n.contains("complete")||n.contains("closed");}
 public String getName(){return name;} public void setName(String v){name=v;} public int getPosition(){return position;} public void setPosition(int v){position=v;}
}
