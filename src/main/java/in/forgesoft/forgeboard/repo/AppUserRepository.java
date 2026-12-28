package in.forgesoft.forgeboard.repo;

import in.forgesoft.forgeboard.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByEmailIgnoreCase(String email);
    Optional<AppUser> findByGoogleSubject(String googleSubject);
    boolean existsByEmailIgnoreCase(String email);

    /** Accepts a time step only once, even when two requests carry the same code. Returns 1 if accepted. */
    @Transactional @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update AppUser u set u.lastTotpStep = :step where u.id = :id and (u.lastTotpStep is null or u.lastTotpStep < :step)")
    int useTotpStep(Long id, long step);

    /** Replaces the recovery codes only if nobody used one in the meantime. Returns 1 if replaced. */
    @Transactional @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update AppUser u set u.recoveryCodes = :next where u.id = :id and u.recoveryCodes = :current")
    int replaceRecoveryCodes(Long id, String current, String next);
}
