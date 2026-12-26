package in.forgesoft.forgeboard.collab;
import org.springframework.stereotype.Service; import java.time.Instant; import java.util.*; import java.util.concurrent.ConcurrentHashMap;
@Service public class FieldLockService {
 private final Map<String,LockInfo> locks=new ConcurrentHashMap<>(); private String key(Long id,String field){return id+":"+field;}
 public synchronized LockInfo acquire(Long id,String field,String user){expire();String k=key(id,field);LockInfo old=locks.get(k);if(old!=null&&!old.username().equals(user))throw new IllegalStateException("This field is being edited by "+old.username()+".");LockInfo v=new LockInfo(id,field,user,Instant.now().plusSeconds(90));locks.put(k,v);return v;}
 public synchronized void assertAvailable(Long id,String field,String user){expire();LockInfo old=locks.get(key(id,field));if(old!=null&&!old.username().equals(user))throw new IllegalStateException("This field is being edited by "+old.username()+".");}
 public synchronized void release(Long id,String field,String user){LockInfo old=locks.get(key(id,field));if(old!=null&&old.username().equals(user))locks.remove(key(id,field));}
 public synchronized List<LockInfo> list(Long id){expire();return locks.values().stream().filter(x->x.taskId().equals(id)).toList();}
 private void expire(){Instant now=Instant.now();locks.entrySet().removeIf(e->e.getValue().expiresAt().isBefore(now));}
}
