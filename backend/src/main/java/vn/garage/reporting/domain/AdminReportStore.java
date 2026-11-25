package vn.garage.reporting.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public interface AdminReportStore {
    List<BookingCountRow> bookingCounts(OffsetDateTime start, OffsetDateTime end);
    RevenueRow revenue(OffsetDateTime start, OffsetDateTime end);
    List<PopularServiceRow> popularServices(OffsetDateTime start, OffsetDateTime end);
    List<LowStockPartRow> lowStockParts(BigDecimal threshold);

    record BookingCountRow(LocalDate date, String status, String source, String vehicleType, long count) { }
    record RevenueRow(long paidTotal, long paidCount, long unpaidTotal, long unpaidCount) { }
    record PopularServiceRow(String serviceName, long bookingCount) { }
    record LowStockPartRow(String code, String name, String unit, String vehicleType, BigDecimal stockQuantity) { }
}
