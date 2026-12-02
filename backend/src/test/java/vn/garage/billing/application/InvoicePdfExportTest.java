package vn.garage.billing.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.garage.billing.domain.InvoiceStore;
import vn.garage.identity.application.StaffDirectory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvoicePdfExportTest {
    private static final OffsetDateTime ISSUED_AT = OffsetDateTime.parse("2026-11-19T08:00:00Z");
    private static final OffsetDateTime PAID_AT = OffsetDateTime.parse("2026-11-19T09:00:00Z");
    private final InvoiceStore store = mock(InvoiceStore.class);
    private final InvoiceLineReader repairLines = mock(InvoiceLineReader.class);
    private final InvoiceOrderContextReader orderContext = mock(InvoiceOrderContextReader.class);
    private final StaffDirectory staff = mock(StaffDirectory.class);
    private final InvoicePdfRenderer renderer = mock(InvoicePdfRenderer.class);
    private final InvoicePdfExport export = new InvoicePdfExport(
            store, repairLines, orderContext, staff, renderer, "Garage Workshop", "0365000343");

    @Test void exportsPdfForPaidInvoiceAndSanitizesFilename() {
        var entry = new InvoiceStore.ListEntry(
                new InvoiceStore.Invoice(7, "INV-123456789ABC", 250_000, "PAID", ISSUED_AT), 19);
        when(store.findById(7)).thenReturn(Optional.of(
                new InvoiceStore.Details(entry, 1, 250_000L, "CASH", 41L, PAID_AT)));
        var context = new InvoiceOrderContextReader.OrderContext(
                "BK-23456789ABCD", "Nguyễn Văn An", "+84912345678",
                "CAR", "30A-123.45", "Honda", "Civic", 12000, ISSUED_AT.minusHours(1), ISSUED_AT);
        var line = new InvoiceLineReader.Line("11", "LABOR", "Thay dầu", "Công", "1.000", 250_000, 250_000);
        when(orderContext.forCompletedOrder(19)).thenReturn(context);
        when(repairLines.forCompletedOrder(19)).thenReturn(List.of(line));
        when(staff.displayNames(List.of(41L))).thenReturn(Map.of(41L, "Lê Thu Ngân"));
        byte[] bytes = "%PDF-1.4".getBytes();
        when(renderer.render(any())).thenReturn(bytes);

        var result = export.exportPaidPdf(7);

        assertEquals("hoa-don-INV-123456789ABC.pdf", result.filename());
        assertArrayEquals(bytes, result.content());
        var captor = ArgumentCaptor.forClass(InvoicePdfRenderer.DocumentData.class);
        verify(renderer).render(captor.capture());
        var doc = captor.getValue();
        assertEquals("Garage Workshop", doc.garageName());
        assertEquals("0365000343", doc.garageHotline());
        assertEquals("INV-123456789ABC", doc.invoiceCode());
        assertEquals("19", doc.repairOrderId());
        assertEquals(250_000, doc.totalAmount());
        assertEquals(250_000, doc.paidAmount());
        assertEquals("CASH", doc.paymentMethod());
        assertEquals("Lê Thu Ngân", doc.paidByDisplayName());
        assertEquals(context, doc.order());
        assertEquals(List.of(line), doc.items());
    }

    @Test void rejectsUnpaidInvoiceBeforeReadingOrderOrRenderingPdf() {
        var entry = new InvoiceStore.ListEntry(
                new InvoiceStore.Invoice(7, "INV-123456789ABC", 250_000, "UNPAID", ISSUED_AT), 19);
        when(store.findById(7)).thenReturn(Optional.of(
                new InvoiceStore.Details(entry, 0, null, null, null, null)));

        assertThrows(InvoicePaymentCommands.NotPaid.class, () -> export.exportPaidPdf(7));
        verifyNoInteractions(orderContext, repairLines, staff, renderer);
    }

    @Test void rejectsInvalidMissingAndInconsistentInvoices() {
        assertThrows(IllegalArgumentException.class, () -> export.exportPaidPdf(0));
        when(store.findById(99)).thenReturn(Optional.empty());
        assertThrows(InvoiceQuery.InvoiceNotFound.class, () -> export.exportPaidPdf(99));

        var corruptEntry = new InvoiceStore.ListEntry(
                new InvoiceStore.Invoice(8, "INV-CORRUPT00001", 100_000, "PAID", ISSUED_AT), 20);
        when(store.findById(8)).thenReturn(Optional.of(
                new InvoiceStore.Details(corruptEntry, 1, null, "CASH", 41L, PAID_AT)));
        assertThrows(InvoiceLineReader.InconsistentInvoiceData.class, () -> export.exportPaidPdf(8));

        verifyNoInteractions(orderContext, repairLines, staff, renderer);
    }
}
