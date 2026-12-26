package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.TaskComment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface TaskCommentRepository extends JpaRepository<TaskComment,Long>{List<TaskComment> findByTaskIdOrderByCreatedAtAsc(Long taskId);}
