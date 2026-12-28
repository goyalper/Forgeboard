package in.forgesoft.forgeboard.repo;

import in.forgesoft.forgeboard.domain.AppNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<AppNotification, Long> {
    List<AppNotification> findTop30ByUserIdOrderByCreatedAtDesc(Long userId);
    List<AppNotification> findByUserIdAndReadFalse(Long userId);
    boolean existsByTaskIdAndUserIdAndType(Long taskId, Long userId, String type);
    Optional<AppNotification> findByTaskIdAndUserIdAndType(Long taskId, Long userId, String type);
    Optional<AppNotification> findByIdAndUserId(Long id, Long userId);
}
