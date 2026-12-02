package vn.garage.billing.application;

import java.time.OffsetDateTime;

/** Read-only port owned by billing so repair supplies customer/vehicle snapshot context without a billing -> repair cycle. */
public interface InvoiceOrderContextReader {
    OrderContext forCompletedOrder(long repairOrderId);

    record OrderContext(
            String bookingCode,
            String contactName,
            String contactPhone,
            String vehicleType,
            String plate,
            String brand,
            String model,
            Integer odometerKm,
            OffsetDateTime receivedAt,
            OffsetDateTime completedAt
    ) { }
}
