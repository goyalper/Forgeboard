package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.WorkspaceMember; import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember,Long>{Optional<WorkspaceMember> findFirstByUserIdOrderById(Long userId); List<WorkspaceMember> findByWorkspaceId(Long workspaceId); Optional<WorkspaceMember> findByWorkspaceIdAndUserId(Long workspaceId,Long userId); long countByWorkspaceId(Long workspaceId); boolean existsByWorkspaceIdAndUserId(Long workspaceId,Long userId);}
