package in.forgesoft.forgeboard.collab;

import java.time.Instant;

/** Data returned by the field-lock API. Kept as a top-level type to avoid
 * nested-class linkage problems during Spring MVC method introspection.
 */
public record LockInfo(Long taskId, String field, String username, Instant expiresAt) {
}
