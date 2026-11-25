package vn.garage.repair.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.garage.catalog.application.BookingServiceCatalog;
import vn.garage.repair.domain.RepairLaborRepository;
import vn.garage.repair.domain.RepairOrderStore;
import vn.garage.repair.domain.RepairPartRepository;
import vn.garage.repair.domain.RepairStatus;
import vn.garage.repair.domain.RepairTotals;
import vn.garage.support.transaction.SqlServerWriteTransactions;

class RepairOrderServiceTest {
    private final RepairOrderStore orders = mock(RepairOrderStore.class);
    private final RepairLaborRepository labor = mock(RepairLaborRepository.class);
    private final RepairPartRepository items = mock(RepairPartRepository.class);
    private final BookingServiceCatalog services = mock(BookingServiceCatalog.class);
    private final SqlServerWriteTransactions writes = mock(SqlServerWriteTransactions.class);
    private final Clock clock = Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC);
    private final RepairOrderService service = new RepairOrderService(orders, labor, items, services, writes, clock);

    @BeforeEach
    void runTransactionsInline() {
        when(writes.execute(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Supplier<Object> work = invocation.getArgument(0);
            return work.get();
        });
    }

    @Test
    void addLaborUsesCongUnitAndAcceptsFractionalQuantity() {
        var context = new RepairOrderStore.RepairOrderContext(7, RepairStatus.IN_PROGRESS, 2, "CAR");
        when(orders.findById(7)).thenReturn(Optional.of(context));
        when(orders.findByIdForUpdate(7)).thenReturn(Optional.of(context));
        when(labor.insertLabor(7, null, "Kiểm tra tổng quát", "Công", new BigDecimal("0.500"), 101L))
                .thenReturn(new RepairLaborRepository.LaborItem(
                        9, 7, null, "Kiểm tra tổng quát", "Công",
                        new BigDecimal("0.500"), BigDecimal.valueOf(101), false));
        when(items.totalLines(7)).thenReturn(List.of(
                new RepairPartRepository.TotalLine(RepairTotals.Type.LABOR, new BigDecimal("0.500"), BigDecimal.valueOf(101), false)));
        when(items.incrementOrderVersion(7)).thenReturn(3L);

        var result = service.addLabor(7, null, "  Kiểm tra tổng quát  ", "0.5", 101L, 2, 41, "STAFF");

        assertEquals("9", result.itemId());
        assertEquals(3, result.version());
        assertEquals(new BigDecimal("51"), result.totals().laborAmount());
        verify(labor).insertLabor(7, null, "Kiểm tra tổng quát", "Công", new BigDecimal("0.500"), 101L);
    }

    @Test
    void addLaborRejectsZeroNegativeAndOverPrecisionQuantities() {
        assertThrows(RepairOrderService.InvalidLaborInput.class,
                () -> service.addLabor(7, null, "Kiểm tra", "0", 50000L, 0, 41, "STAFF"));
        assertThrows(RepairOrderService.InvalidLaborInput.class,
                () -> service.addLabor(7, null, "Kiểm tra", "-1", 50000L, 0, 41, "STAFF"));
        assertThrows(RepairOrderService.InvalidLaborInput.class,
                () -> service.addLabor(7, null, "Kiểm tra", "0.1234", 50000L, 0, 41, "STAFF"));
        verifyNoInteractions(orders, labor, items);
    }
}
