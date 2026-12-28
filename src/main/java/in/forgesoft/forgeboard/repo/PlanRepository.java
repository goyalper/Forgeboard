package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.Plan; import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
public interface PlanRepository extends JpaRepository<Plan,Long>{
 Optional<Plan> findByPlanKey(String planKey); boolean existsByPlanKey(String planKey); List<Plan> findAllByOrderByPricePaiseAscIdAsc(); List<Plan> findByOnSaleTrueOrderByPricePaiseAscIdAsc();
}
