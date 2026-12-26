package in.forgesoft.forgeboard.api;
import jakarta.persistence.OptimisticLockException; import org.springframework.dao.OptimisticLockingFailureException; import org.springframework.http.*; import org.springframework.web.bind.annotation.*; import java.util.Map;
@RestControllerAdvice
public class GlobalExceptionHandler {
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Map<String,String>> conflict(IllegalStateException e){return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",e.getMessage()==null?"Conflict":e.getMessage()));}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Map<String,String>> badRequest(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()==null?"Invalid request":e.getMessage()));}
 @ExceptionHandler({OptimisticLockException.class,OptimisticLockingFailureException.class}) public ResponseEntity<Map<String,String>> stale(Exception e){return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error","This item changed while you were editing it. Refresh and try again."));}
 @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class) public ResponseEntity<Map<String,String>> invalid(Exception e){return ResponseEntity.badRequest().body(Map.of("error","Please check the submitted values."));}
}
