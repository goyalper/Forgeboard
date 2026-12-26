package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.TaskAttachment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface TaskAttachmentRepository extends JpaRepository<TaskAttachment,Long>{List<TaskAttachment> findByTaskIdOrderByUploadedAtDesc(Long taskId);}
