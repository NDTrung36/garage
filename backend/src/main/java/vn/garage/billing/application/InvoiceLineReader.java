package vn.garage.billing.application;

import java.util.List;

/** Read-only port owned by billing so repair implements it without creating a billing -> repair dependency cycle. */
public interface InvoiceLineReader {
    List<Line> forCompletedOrder(long repairOrderId);

    record Line(String id, String type, String description, String unit,
                String quantity, long unitPrice, long lineTotal) { }

    class InconsistentInvoiceData extends RuntimeException { }
}
