package vn.garage.billing.application;

import java.time.OffsetDateTime;
import java.util.List;

public interface InvoicePdfRenderer {
    byte[] render(DocumentData data);

    record DocumentData(
            String garageName,
            String garageHotline,
            String invoiceCode,
            String repairOrderId,
            OffsetDateTime issuedAt,
            long totalAmount,
            long paidAmount,
            String paymentMethod,
            String paidByDisplayName,
            OffsetDateTime paidAt,
            InvoiceOrderContextReader.OrderContext order,
            List<InvoiceLineReader.Line> items
    ) { }
}
