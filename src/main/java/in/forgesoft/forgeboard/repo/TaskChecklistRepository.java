package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.TaskChecklistItem; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface TaskChecklistRepository extends JpaRepository<TaskChecklistItem,Long>{
 List<TaskChecklistItem> findByTaskIdOrderByPosition(Long taskId);
 interface Count{Long getTaskId();long getTotal();long getDone();}
 @org.springframework.data.jpa.repository.Query("select i.taskId as taskId,count(i) as total,sum(case when i.completed=true then 1 else 0 end) as done from TaskChecklistItem i where i.taskId in (select t.id from Task t where t.boardId=:boardId) group by i.taskId")
 List<Count> countByBoard(@org.springframework.data.repository.query.Param("boardId") Long boardId);
}
