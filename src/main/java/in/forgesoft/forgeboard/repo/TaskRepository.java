package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface TaskRepository extends JpaRepository<Task,Long>{
 List<Task> findByBoardIdOrderById(Long boardId);
 List<Task> findByBoardIdOrderByPositionAscIdAsc(Long boardId);
 List<Task> findByBoardIdInOrderById(java.util.Collection<Long> boardIds);
 List<Task> findByColumnIdOrderByPositionAscIdAsc(Long columnId);
 long countByBoardId(Long boardId);
 List<Task> findByReminderEnabledTrueAndDueDate(java.time.LocalDate dueDate);
}
