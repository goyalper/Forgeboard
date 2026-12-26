package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.TaskChecklistItem; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface TaskChecklistRepository extends JpaRepository<TaskChecklistItem,Long>{List<TaskChecklistItem> findByTaskIdOrderByPosition(Long taskId);}
