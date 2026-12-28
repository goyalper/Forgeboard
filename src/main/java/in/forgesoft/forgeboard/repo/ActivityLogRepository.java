package in.forgesoft.forgeboard.repo;

import in.forgesoft.forgeboard.domain.ActivityLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import java.util.Collection;
import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {
    List<ActivityLog> findTop100ByWorkspaceIdOrderByCreatedAtDesc(Long workspaceId);
    List<ActivityLog> findTop100ByWorkspaceIdAndBoardIdOrderByCreatedAtDesc(Long workspaceId, Long boardId);
    List<ActivityLog> findByWorkspaceIdAndActorIdAndAction(Long workspaceId, Long actorId, String action);
    /** The newest events that are about no task or one of these tasks. */
    @Query("select l from ActivityLog l where l.workspaceId = :workspaceId and (l.taskId is null or l.taskId in :taskIds) order by l.createdAt desc")
    List<ActivityLog> newestAbout(Long workspaceId, Collection<Long> taskIds, Limit limit);
    @Query("select l from ActivityLog l where l.workspaceId = :workspaceId and l.boardId = :boardId and (l.taskId is null or l.taskId in :taskIds) order by l.createdAt desc")
    List<ActivityLog> newestOnBoardAbout(Long workspaceId, Long boardId, Collection<Long> taskIds, Limit limit);
    List<ActivityLog> findByWorkspaceIdAndTaskIdOrderByIdAsc(Long workspaceId, Long taskId);
    List<ActivityLog> findByWorkspaceIdAndBoardIdOrderByIdAsc(Long workspaceId, Long boardId);
    List<ActivityLog> findByWorkspaceIdOrderByIdAsc(Long workspaceId);
}
