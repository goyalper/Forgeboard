package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.Board; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface BoardRepository extends JpaRepository<Board,Long>{List<Board> findByWorkspaceIdAndArchivedFalseOrderById(Long workspaceId); long countByWorkspaceIdAndArchivedFalse(Long workspaceId);
}
