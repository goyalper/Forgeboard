package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.SupportAttachment; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface SupportAttachmentRepository extends JpaRepository<SupportAttachment,Long>{List<SupportAttachment> findByTicketIdOrderByUploadedAtDesc(Long ticketId);}
