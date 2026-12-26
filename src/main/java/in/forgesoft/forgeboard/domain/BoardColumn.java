package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
@Entity @Table(name="board_columns")
public class BoardColumn {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private Long boardId; @Column(nullable=false) private String name; private int position;
 public Long getId(){return id;} public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
 public String getName(){return name;} public void setName(String v){name=v;} public int getPosition(){return position;} public void setPosition(int v){position=v;}
}
