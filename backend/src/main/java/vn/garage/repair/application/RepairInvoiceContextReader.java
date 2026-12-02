package vn.garage.repair.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.garage.billing.application.InvoiceLineReader;
import vn.garage.billing.application.InvoiceOrderContextReader;
import vn.garage.repair.domain.RepairOrderStore;
import vn.garage.repair.domain.RepairStatus;

@Service
public class RepairInvoiceContextReader implements InvoiceOrderContextReader {
    private final RepairOrderStore orders;

    public RepairInvoiceContextReader(RepairOrderStore orders) {
        this.orders = orders;
    }

    @Override
    @Transactional(readOnly = true)
    public OrderContext forCompletedOrder(long repairOrderId) {
        var order = orders.findDetails(repairOrderId)
                .orElseThrow(InvoiceLineReader.InconsistentInvoiceData::new);
        if (order.status() != RepairStatus.COMPLETED) {
            throw new InvoiceLineReader.InconsistentInvoiceData();
        }
        return new OrderContext(
                order.bookingCode(),
                order.contactName(),
                order.contactPhone(),
                order.vehicleType(),
                order.plate(),
                order.brand(),
                order.model(),
                order.odometerKm(),
                order.receivedAt(),
                order.completedAt()
        );
    }
}
