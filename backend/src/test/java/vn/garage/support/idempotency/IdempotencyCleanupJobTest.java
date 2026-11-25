package vn.garage.support.idempotency;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IdempotencyCleanupJobTest {
    @Test
    void drainsMultipleBatchesUntilRemainderAndCapsIterations() {
        var store = mock(JdbcIdempotencyStore.class);
        when(store.deleteExpiredBatch(eq(500), any())).thenReturn(500, 500, 120);
        var job = new IdempotencyCleanupJob(store, Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC));

        assertEquals(1120, job.cleanExpiredBatch());
        verify(store, times(3)).deleteExpiredBatch(eq(500), any());
    }
}
