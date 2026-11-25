package vn.garage.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminReportQuery {
    private static final ZoneId GARAGE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal MAX_LOW_STOCK_THRESHOLD = new BigDecimal("1000000");
    private final JdbcTemplate db;

    public AdminReportQuery(JdbcTemplate db) { this.db = db; }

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
        var bookings = db.query("""
                SELECT CAST(b.created_at AT TIME ZONE 'SE Asia Standard Time' AS date) AS report_date,
                       b.status, b.source, b.vehicle_type_snapshot AS vehicle_type, COUNT_BIG(*) AS total
                FROM dbo.bookings b WHERE b.created_at>=? AND b.created_at<?
                GROUP BY CAST(b.created_at AT TIME ZONE 'SE Asia Standard Time' AS date),
                         b.status, b.source, b.vehicle_type_snapshot
                ORDER BY report_date, b.status, b.source, b.vehicle_type_snapshot
                """, (rs, row) -> new BookingCount(rs.getObject("report_date", LocalDate.class),
                rs.getString("status"), rs.getString("source"), rs.getString("vehicle_type"), rs.getLong("total")), start, end);
        var revenue = db.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN payment_status='PAID' AND paid_at>=? AND paid_at<? THEN paid_amount ELSE 0 END),0) AS paid_total,
                       SUM(CASE WHEN payment_status='PAID' AND paid_at>=? AND paid_at<? THEN 1 ELSE 0 END) AS paid_count,
                       COALESCE(SUM(CASE WHEN payment_status='UNPAID' AND issued_at>=? AND issued_at<? THEN total_amount ELSE 0 END),0) AS unpaid_total,
                       SUM(CASE WHEN payment_status='UNPAID' AND issued_at>=? AND issued_at<? THEN 1 ELSE 0 END) AS unpaid_count
                FROM dbo.invoices
                """, (rs, row) -> new Revenue(rs.getLong("paid_total"), rs.getLong("paid_count"),
                rs.getLong("unpaid_total"), rs.getLong("unpaid_count")), start, end, start, end, start, end, start, end);
        var services = db.query("""
                SELECT TOP (10) bs.service_name_snapshot AS service_name, COUNT_BIG(*) AS total
                FROM dbo.booking_services bs JOIN dbo.bookings b ON b.id=bs.booking_id
                WHERE b.created_at>=? AND b.created_at<?
                GROUP BY bs.service_name_snapshot ORDER BY total DESC, service_name
                """, (rs, row) -> new PopularService(rs.getString("service_name"), rs.getLong("total")), start, end);
        var lowStock = db.query("""
                SELECT code, name, unit, vehicle_type, stock_quantity
                FROM dbo.parts WHERE active=1 AND stock_quantity<=?
                ORDER BY stock_quantity, name, id
                """, (rs, row) -> new LowStockPart(rs.getString("code"), rs.getString("name"), rs.getString("unit"),
                rs.getString("vehicle_type"), rs.getBigDecimal("stock_quantity")), normalizedThreshold);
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
