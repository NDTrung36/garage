package vn.garage.repair.application;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.garage.billing.application.InvoiceLineReader;
import vn.garage.repair.domain.RepairLaborRepository;
import vn.garage.repair.domain.RepairOrderStore;
import vn.garage.repair.domain.RepairPartRepository;
import vn.garage.repair.domain.RepairStatus;
import vn.garage.repair.domain.RepairTotals;

@Service
public class RepairInvoiceLines implements InvoiceLineReader {
    private final RepairOrderStore orders;
    private final RepairLaborRepository labor;
    private final RepairPartRepository parts;

    public RepairInvoiceLines(RepairOrderStore orders, RepairLaborRepository labor, RepairPartRepository parts) {
        this.orders = orders;
        this.labor = labor;
        this.parts = parts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceLineReader.Line> forCompletedOrder(long orderId) {
        var order = orders.findById(orderId).orElseThrow(InvoiceLineReader.InconsistentInvoiceData::new);
        if (order.status() != RepairStatus.COMPLETED) {
            throw new InvoiceLineReader.InconsistentInvoiceData();
        }
        // Both repositories return rows in ascending ID order. The labor query excludes voided rows.
        List<InvoiceLineReader.Line> lines = new ArrayList<>();
        for (var item : labor.laborItems(orderId)) {
            lines.add(new InvoiceLineReader.Line(Long.toString(item.id()), RepairTotals.Type.LABOR.name(),
                    item.description(), item.unit(), item.quantity().setScale(3).toPlainString(),
                    item.unitPrice().longValueExact(), item.lineTotal().longValueExact()));
        }
        for (var item : parts.partItems(orderId)) {
            if (item.quantity().signum() == 0) continue;
            var amount = new RepairTotals.Line(RepairTotals.Type.PART, item.quantity(), item.unitPrice(), false)
                    .lineTotal();
            lines.add(new InvoiceLineReader.Line(Long.toString(item.id()), RepairTotals.Type.PART.name(),
                    item.description(), item.unit(), item.quantity().setScale(3).toPlainString(),
                    item.unitPrice().longValueExact(), amount.longValueExact()));
        }
        return List.copyOf(lines);
    }
}
