package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.PaymentOrder; import org.springframework.data.jpa.repository.JpaRepository; import java.util.Optional;
public interface PaymentOrderRepository extends JpaRepository<PaymentOrder,Long>{Optional<PaymentOrder> findByProviderOrderId(String id);}
