package vn.garage.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.garage.reporting.domain.AdminReportStore;

@Service
public class AdminReportQuery {
    private static final ZoneId GARAGE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal MAX_LOW_STOCK_THRESHOLD = new BigDecimal("1000000");
    private final AdminReportStore store;

    public AdminReportQuery(AdminReportStore store) { this.store = store; }

    @Transactional(readOnly = true)
    public Report load(LocalDate from, LocalDate through, BigDecimal lowStockThreshold) {
        if (from == null || through == null || through.isBefore(from)
                || through.isAfter(from.plusDays(365)) || lowStockThreshold == null
                || lowStockThreshold.compareTo(BigDecimal.ZERO) < 0
                || lowStockThreshold.compareTo(MAX_LOW_STOCK_THRESHOLD) > 0
                || lowStockThreshold.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("INVALID_REPORT_FILTER");
        }
        BigDecimal normalizedThreshold = lowStockThreshold.stripTrailingZeros();
        if (normalizedThreshold.scale() < 0) normalizedThreshold = normalizedThreshold.setScale(0);
        OffsetDateTime start = from.atStartOfDay(GARAGE_ZONE).toOffsetDateTime();
        OffsetDateTime end = through.plusDays(1).atStartOfDay(GARAGE_ZONE).toOffsetDateTime();
        var bookings = store.bookingCounts(start, end).stream()
                .map(row -> new BookingCount(row.date(), row.status(), row.source(), row.vehicleType(), row.count()))
                .toList();
        var rev = store.revenue(start, end);
        var revenue = new Revenue(rev.paidTotal(), rev.paidCount(), rev.unpaidTotal(), rev.unpaidCount());
        var services = store.popularServices(start, end).stream()
                .map(row -> new PopularService(row.serviceName(), row.bookingCount()))
                .toList();
        var lowStock = store.lowStockParts(normalizedThreshold).stream()
                .map(row -> new LowStockPart(row.code(), row.name(), row.unit(), row.vehicleType(), row.stockQuantity()))
                .toList();
        return new Report(from, through, normalizedThreshold, bookings, revenue, services, lowStock);
    }

    public record Report(LocalDate from, LocalDate through, BigDecimal lowStockThreshold, List<BookingCount> bookings,
                         Revenue revenue, List<PopularService> popularServices, List<LowStockPart> lowStockParts) { }
    public record BookingCount(LocalDate date, String status, String source, String vehicleType, long count) { }
    public record Revenue(long paidTotal, long paidCount, long unpaidTotal, long unpaidCount) { }
    public record PopularService(String serviceName, long bookingCount) { }
    public record LowStockPart(String code, String name, String unit, String vehicleType,
                               java.math.BigDecimal stockQuantity) { }
}
