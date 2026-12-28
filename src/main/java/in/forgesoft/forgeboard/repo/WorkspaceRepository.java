package in.forgesoft.forgeboard.repo;
import in.forgesoft.forgeboard.domain.Workspace; import org.springframework.data.jpa.repository.JpaRepository;
public interface WorkspaceRepository extends JpaRepository<Workspace,Long>{
 java.util.Optional<Workspace> findByCompanyCode(String companyCode); boolean existsByCompanyCode(String companyCode); java.util.List<Workspace> findByCompanyCodeIsNull();
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @org.springframework.data.jpa.repository.Query("select w from Workspace w where w.id = :id") java.util.Optional<Workspace> lockById(Long id);
}
