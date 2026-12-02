package vn.garage.repair.application;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vn.garage.billing.application.InvoiceLineReader;
import vn.garage.repair.domain.BookingStore;
import vn.garage.repair.domain.RepairOrderStore;
import vn.garage.repair.domain.RepairStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RepairInvoiceContextReaderTest {
    private static final OffsetDateTime AT = OffsetDateTime.parse("2026-11-19T08:00:00Z");
    private final RepairOrderStore orders = mock(RepairOrderStore.class);
    private final RepairInvoiceContextReader reader = new RepairInvoiceContextReader(orders);

    @Test void returnsCustomerAndVehicleContextForCompletedOrder() {
        when(orders.findDetails(19)).thenReturn(Optional.of(new RepairOrderStore.RepairOrderData(
                19, 5, "BK-123456789ABC", "ONLINE", BookingStore.BookingStatus.COMPLETED,
                RepairStatus.COMPLETED, 2, 15000, "Trầy nhẹ cản trước", "Ghi chú nội bộ mật",
                10, AT.minusHours(1), 10L, AT, "CAR", "Nguyễn Văn An", "+84912345678",
                "30A-123.45", "Toyota", "Vios")));

        var context = reader.forCompletedOrder(19);

        assertEquals("BK-123456789ABC", context.bookingCode());
        assertEquals("Nguyễn Văn An", context.contactName());
        assertEquals("+84912345678", context.contactPhone());
        assertEquals("CAR", context.vehicleType());
        assertEquals("30A-123.45", context.plate());
        assertEquals("Toyota", context.brand());
        assertEquals("Vios", context.model());
        assertEquals(15000, context.odometerKm());
    }

    @Test void rejectsMissingOrInProgressOrderAsInconsistentInvoiceData() {
        when(orders.findDetails(99)).thenReturn(Optional.empty());
        assertThrows(InvoiceLineReader.InconsistentInvoiceData.class, () -> reader.forCompletedOrder(99));

        when(orders.findDetails(20)).thenReturn(Optional.of(new RepairOrderStore.RepairOrderData(
                20, 6, "BK-123456789ABD", "WALK_IN", BookingStore.BookingStatus.CHECKED_IN,
                RepairStatus.IN_PROGRESS, 0, null, null, null,
                10, AT, null, null, "MOTORBIKE", "Trần B", "+84987654321",
                "29B1-111.11", null, null)));
        assertThrows(InvoiceLineReader.InconsistentInvoiceData.class, () -> reader.forCompletedOrder(20));
    }
}
