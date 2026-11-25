package vn.garage.reporting.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.garage.reporting.domain.AdminReportStore;

@Repository
public class JdbcAdminReportStore implements AdminReportStore {
    private final JdbcTemplate db;

    public JdbcAdminReportStore(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public List<BookingCountRow> bookingCounts(OffsetDateTime start, OffsetDateTime end) {
        return db.query("""
                SELECT CAST(b.created_at AT TIME ZONE 'SE Asia Standard Time' AS date) AS report_date,
                       b.status, b.source, b.vehicle_type_snapshot AS vehicle_type, COUNT_BIG(*) AS total
                FROM dbo.bookings b WHERE b.created_at>=? AND b.created_at<?
                GROUP BY CAST(b.created_at AT TIME ZONE 'SE Asia Standard Time' AS date),
                         b.status, b.source, b.vehicle_type_snapshot
                ORDER BY report_date, b.status, b.source, b.vehicle_type_snapshot
                """, (rs, row) -> new BookingCountRow(rs.getObject("report_date", LocalDate.class),
                rs.getString("status"), rs.getString("source"), rs.getString("vehicle_type"), rs.getLong("total")),
                start, end);
    }

    @Override
    public RevenueRow revenue(OffsetDateTime start, OffsetDateTime end) {
        return db.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN payment_status='PAID' AND paid_at>=? AND paid_at<? THEN paid_amount ELSE 0 END),0) AS paid_total,
                       SUM(CASE WHEN payment_status='PAID' AND paid_at>=? AND paid_at<? THEN 1 ELSE 0 END) AS paid_count,
                       COALESCE(SUM(CASE WHEN payment_status='UNPAID' AND issued_at>=? AND issued_at<? THEN total_amount ELSE 0 END),0) AS unpaid_total,
                       SUM(CASE WHEN payment_status='UNPAID' AND issued_at>=? AND issued_at<? THEN 1 ELSE 0 END) AS unpaid_count
                FROM dbo.invoices
                """, (rs, row) -> new RevenueRow(rs.getLong("paid_total"), rs.getLong("paid_count"),
                rs.getLong("unpaid_total"), rs.getLong("unpaid_count")),
                start, end, start, end, start, end, start, end);
    }

    @Override
    public List<PopularServiceRow> popularServices(OffsetDateTime start, OffsetDateTime end) {
        return db.query("""
                SELECT TOP (10) bs.service_name_snapshot AS service_name, COUNT_BIG(*) AS total
                FROM dbo.booking_services bs JOIN dbo.bookings b ON b.id=bs.booking_id
                WHERE b.created_at>=? AND b.created_at<?
                GROUP BY bs.service_name_snapshot ORDER BY total DESC, service_name
                """, (rs, row) -> new PopularServiceRow(rs.getString("service_name"), rs.getLong("total")),
                start, end);
    }

    @Override
    public List<LowStockPartRow> lowStockParts(BigDecimal threshold) {
        return db.query("""
                SELECT code, name, unit, vehicle_type, stock_quantity
                FROM dbo.parts WHERE active=1 AND stock_quantity<=?
                ORDER BY stock_quantity, name, id
                """, (rs, row) -> new LowStockPartRow(rs.getString("code"), rs.getString("name"),
                rs.getString("unit"), rs.getString("vehicle_type"), rs.getBigDecimal("stock_quantity")),
                threshold);
    }
}
