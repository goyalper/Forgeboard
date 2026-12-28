package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import java.util.List;
import java.util.Optional;
public interface TaskRepository extends JpaRepository<Task,Long>{
 List<Task> findByBoardIdOrderById(Long boardId);
 List<Task> findByBoardIdOrderByPositionAscIdAsc(Long boardId);
 List<Task> findByBoardIdInOrderById(java.util.Collection<Long> boardIds);
 List<Task> findByColumnIdOrderByPositionAscIdAsc(Long columnId);
 @Query("select t from Task t where :userId member of t.assigneeIds order by t.id") List<Task> assignedTo(Long userId);
 @Query("select t from Task t where t.assigneeIds is empty and t.assignee is not null and t.assignee<>'' and lower(t.assignee)<>'unassigned'") List<Task> withUnlinkedAssignee();
 // Native, because deleted tasks are invisible to everything else.
 @Query(value="select board_id from tasks where id=:id and deleted_at is not null",nativeQuery=true) Optional<Long> boardOfDeleted(Long id);
 @Query(value="select id from tasks where deleted_at < :time",nativeQuery=true) List<Long> deletedBefore(java.time.Instant time);
 @Query(value="select id from tasks where board_id=:boardId",nativeQuery=true) List<Long> allIdsOnBoard(Long boardId);
 @Modifying(flushAutomatically=true,clearAutomatically=true) @Query(value="update tasks set deleted_at=null where id=:id",nativeQuery=true) void undelete(Long id);
 @Modifying(flushAutomatically=true) @Query(value="delete from task_given_subtasks where task_id=:id",nativeQuery=true) void purgeSubtaskKeys(Long id);
 @Modifying(flushAutomatically=true) @Query(value="delete from task_assignees where task_id=:id",nativeQuery=true) void purgeAssignees(Long id);
 @Modifying(flushAutomatically=true) @Query(value="delete from tasks where id=:id",nativeQuery=true) void purge(Long id);
 long countByBoardId(Long boardId);
 List<Task> findByReminderEnabledTrueAndDueDate(java.time.LocalDate dueDate);
}
