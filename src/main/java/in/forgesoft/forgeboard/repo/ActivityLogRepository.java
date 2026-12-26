package in.forgesoft.forgeboard.repo;

import in.forgesoft.forgeboard.domain.ActivityLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {
    List<ActivityLog> findTop100ByWorkspaceIdOrderByCreatedAtDesc(Long workspaceId);
    List<ActivityLog> findByWorkspaceIdAndTaskIdOrderByIdAsc(Long workspaceId, Long taskId);
    List<ActivityLog> findByWorkspaceIdAndBoardIdOrderByIdAsc(Long workspaceId, Long boardId);
    List<ActivityLog> findByWorkspaceIdOrderByIdAsc(Long workspaceId);
}
