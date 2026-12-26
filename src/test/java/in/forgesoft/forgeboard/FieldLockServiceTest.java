package in.forgesoft.forgeboard;

import in.forgesoft.forgeboard.collab.FieldLockService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FieldLockServiceTest {
    @Test
    void onlyOneUserCanOwnAFieldLease() {
        FieldLockService locks = new FieldLockService();
        locks.acquire(7L, "description", "alex@example.com");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> locks.acquire(7L, "description", "sam@example.com"));
        assertTrue(error.getMessage().contains("alex@example.com"));
    }

    @Test
    void sameUserCanRenewAndReleaseAFieldLease() {
        FieldLockService locks = new FieldLockService();
        var first = locks.acquire(7L, "title", "alex@example.com");
        var renewed = locks.acquire(7L, "title", "alex@example.com");
        assertEquals(first.taskId(), renewed.taskId());
        assertEquals(1, locks.list(7L).size());
        locks.release(7L, "title", "alex@example.com");
        assertTrue(locks.list(7L).isEmpty());
    }

    @Test
    void lockOnAnotherTaskDoesNotBlockTheField() {
        FieldLockService locks = new FieldLockService();
        locks.acquire(7L, "title", "alex@example.com");
        assertDoesNotThrow(() -> locks.acquire(8L, "title", "sam@example.com"));
    }
}
