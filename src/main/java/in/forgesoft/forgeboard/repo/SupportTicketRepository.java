package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.SupportTicket; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface SupportTicketRepository extends JpaRepository<SupportTicket,Long>{List<SupportTicket> findByWorkspaceIdOrderByCreatedAtDesc(Long workspaceId); List<SupportTicket> findAllByOrderByCreatedAtDesc();}
