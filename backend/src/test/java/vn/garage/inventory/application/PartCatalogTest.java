package vn.garage.inventory.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vn.garage.inventory.domain.PartRepository;
import vn.garage.inventory.domain.PartView;
import vn.garage.support.audit.AuditWriter;
import vn.garage.support.transaction.SqlServerWriteTransactions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PartCatalogTest {
    @Test
    void updateUsesWriteTransactionAndAuditsLockedBeforeSnapshot() {
        var repo = mock(PartRepository.class);
        var audit = mock(AuditWriter.class);
        var writes = mock(SqlServerWriteTransactions.class);
        when(writes.execute(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        var now = OffsetDateTime.parse("2026-11-25T10:00:00Z");
        var before = new PartView("7", "OIL-1", "Dầu cũ", "Lít", "MOTORBIKE", 120_000L, "5.000", true, 2L, now, now);
        var after = new PartView("7", "OIL-1", "Dầu mới", "Lít", "MOTORBIKE", 130_000L, "5.000", true, 3L, now, now);
        when(repo.updateWithBefore(7L, "Dầu mới", null, null, 130_000L, null, 2L))
                .thenReturn(Optional.of(new PartRepository.UpdatedPart(before, after)));

        var catalog = new PartCatalog(repo, audit, writes);
        var updated = catalog.update(7L, "Dầu mới", null, null, 130_000L, null, 2L, "ADMIN", 1L);

        assertEquals("Dầu mới", updated.name());
        assertEquals(3L, updated.version());
        verify(writes).execute(any());
        verify(repo, never()).findById(anyLong());
        verify(repo).updateWithBefore(7L, "Dầu mới", null, null, 130_000L, null, 2L);
        verify(audit).write(eq(1L), eq("PART_UPDATED"), eq("part"), eq(7L), isNull(), any(), any());
    }
}
