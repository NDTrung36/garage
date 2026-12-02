package vn.garage.billing.application;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.garage.billing.domain.InvoiceStore;
import vn.garage.billing.domain.InvoiceStore.PaymentStatus;
import vn.garage.identity.application.StaffDirectory;

@Service
public class InvoicePdfExport {
    private final InvoiceStore invoices;
    private final InvoiceLineReader repairLines;
    private final InvoiceOrderContextReader orderContext;
    private final StaffDirectory staff;
    private final InvoicePdfRenderer renderer;
    private final String garageName;
    private final String garageHotline;

    public InvoicePdfExport(
            InvoiceStore invoices,
            InvoiceLineReader repairLines,
            InvoiceOrderContextReader orderContext,
            StaffDirectory staff,
            InvoicePdfRenderer renderer,
            @Value("${garage.notifications.garage-name:Garage Workshop}") String garageName,
            @Value("${garage.billing.hotline:0365000343}") String garageHotline) {
        this.invoices = invoices;
        this.repairLines = repairLines;
        this.orderContext = orderContext;
        this.staff = staff;
        this.renderer = renderer;
        this.garageName = garageName == null || garageName.isBlank() ? "Garage Workshop" : garageName.trim();
        this.garageHotline = garageHotline == null ? "" : garageHotline.trim();
    }

    @Transactional(readOnly = true)
    public ExportedPdf exportPaidPdf(long id) {
        if (id < 1) throw new IllegalArgumentException("INVALID_INPUT");
        var details = invoices.findById(id).orElseThrow(InvoiceQuery.InvoiceNotFound::new);
        var entry = details.entry();
        var invoice = entry.invoice();
        if (!PaymentStatus.PAID.name().equals(invoice.paymentStatus())) {
            throw new InvoicePaymentCommands.NotPaid();
        }
        if (details.paidAmount() == null || details.paymentMethod() == null || details.paidAt() == null) {
            throw new InvoiceLineReader.InconsistentInvoiceData();
        }
        var order = orderContext.forCompletedOrder(entry.repairOrderId());
        var lines = repairLines.forCompletedOrder(entry.repairOrderId());
        Long paidBy = details.paidBy();
        String displayName = paidBy == null ? null : staff.displayNames(List.of(paidBy)).get(paidBy);
        if (displayName == null || displayName.isBlank()) {
            displayName = paidBy == null ? "—" : "Nhân viên #" + paidBy;
        }
        var document = new InvoicePdfRenderer.DocumentData(
                garageName,
                garageHotline,
                invoice.code(),
                Long.toString(entry.repairOrderId()),
                invoice.issuedAt(),
                invoice.totalAmount(),
                details.paidAmount(),
                details.paymentMethod(),
                displayName,
                details.paidAt(),
                order,
                lines
        );
        byte[] content = renderer.render(document);
        String safeCode = invoice.code() == null ? "" : invoice.code().replaceAll("[^A-Za-z0-9_-]", "");
        String filename = "hoa-don-" + (safeCode.isEmpty() ? Long.toString(invoice.id()) : safeCode) + ".pdf";
        return new ExportedPdf(filename, content);
    }

    public record ExportedPdf(String filename, byte[] content) { }
}
