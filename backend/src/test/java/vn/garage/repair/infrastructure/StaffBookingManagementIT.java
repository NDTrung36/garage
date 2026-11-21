package vn.garage.repair.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import vn.garage.repair.application.StaffBookingCommands;
import vn.garage.repair.application.VehicleIntakeService;
import vn.garage.support.audit.JdbcAuditWriter;
import vn.garage.support.idempotency.IdempotencyExecutor;
import vn.garage.support.idempotency.JdbcIdempotencyStore;
import vn.garage.support.transaction.SqlServerWriteTransactions;

class StaffBookingManagementIT {
    private static String url;
    private static Properties credentials;

    @BeforeAll static void prepareDedicatedDatabase() throws Exception {
        url = System.getenv("MIGRATION_TEST_URL");
        assertNotNull(url, "Set MIGRATION_TEST_URL to a dedicated SQL Server test database");
        credentials = new Properties();
        String user = System.getenv("MIGRATION_TEST_USERNAME");
        String password = System.getenv("MIGRATION_TEST_PASSWORD");
        if (user != null && !user.isBlank()) credentials.setProperty("user", user);
        if (password != null && !password.isBlank()) credentials.setProperty("password", password);
        try (Connection connection = DriverManager.getConnection(url, credentials);
             var statement = connection.createStatement(); var result = statement.executeQuery("SELECT DB_NAME()")) {
            assertTrue(result.next());
            assertTrue(result.getString(1).matches("garage_migration_test(?:_[a-z0-9]+)?"),
                    "Refusing to use a non-test database");
        }
        Flyway.configure().dataSource(url, credentials.getProperty("user"), credentials.getProperty("password"))
                .locations("classpath:db/migration").defaultSchema("dbo").cleanDisabled(true)
                .baselineOnMigrate(false).validateOnMigrate(true).load().migrate();
    }

    @Test void rescheduleMovesTheBookingAndReplaysOneAuditedResult() {
        DriverManagerDataSource source = dataSource();
        JdbcTemplate db = new JdbcTemplate(source);
        String token = token();
        var fixture = OnlineCheckInIT.createFixture(db, token,
                OffsetDateTime.parse("2031-01-06T08:00:00+07:00"));
        OffsetDateTime targetStart = OffsetDateTime.parse("2031-01-07T10:00:00+07:00")
                .plusDays(Math.floorMod(token.hashCode(), 6));
        long targetSlot = db.queryForObject("""
                INSERT dbo.appointment_slots(starts_at,ends_at,vehicle_type,capacity,closed)
                OUTPUT INSERTED.id VALUES(?,?,'CAR',1,0)
                """, Long.class, targetStart, targetStart.plusHours(1));
        String key = "reschedule-" + token;
        try {
            var commands = commands(db, source, Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC));
            var first = commands.reschedule(fixture.bookingId(), targetSlot, 0, "  Khách đổi giờ  ", key,
                    fixture.userId());
            var replay = commands.reschedule(fixture.bookingId(), targetSlot, 0, "Khách đổi giờ", key,
                    fixture.userId());

            assertEquals(first.body(), replay.body());
            assertTrue(replay.replayed());
            assertEquals("CONFIRMED", status(db, fixture.bookingId()));
            assertEquals(targetSlot, db.queryForObject("SELECT slot_id FROM dbo.bookings WHERE id=?", Long.class,
                    fixture.bookingId()));
            assertEquals(1L, db.queryForObject("SELECT version FROM dbo.bookings WHERE id=?", Long.class,
                    fixture.bookingId()));
            assertEquals("Khách đổi giờ", db.queryForObject("SELECT status_reason FROM dbo.bookings WHERE id=?",
                    String.class, fixture.bookingId()));
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.audit_logs WHERE entity_type='BOOKING' AND entity_id=? AND action='BOOKING_RESCHEDULED'",
                    fixture.bookingId()));
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.idempotency_records WHERE scope=? AND request_key=?",
                    "repair.booking.reschedule:actor:" + fixture.userId(), key));
            assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.bookings WHERE slot_id=? AND status IN ('CONFIRMED','CHECKED_IN','COMPLETED')",
                    fixture.slotId()));
        } finally {
            cleanupManagement(db, fixture, "repair.booking.reschedule:actor:" + fixture.userId(), key);
            OnlineCheckInIT.cleanup(db, fixture);
            db.update("DELETE FROM dbo.appointment_slots WHERE id=?", targetSlot);
        }
    }

    @Test void cancellationRequiresReasonReleasesCapacityAndReplays() {
        DriverManagerDataSource source = dataSource();
        JdbcTemplate db = new JdbcTemplate(source);
        String token = token();
        var fixture = OnlineCheckInIT.createFixture(db, token,
                OffsetDateTime.parse("2031-01-07T08:00:00+07:00"));
        String key = "cancel-" + token;
        String scope = "repair.booking.cancel:actor:" + fixture.userId();
        try {
            var commands = commands(db, source, Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC));
            assertThrows(IllegalArgumentException.class,
                    () -> commands.cancel(fixture.bookingId(), 0, " ", key, fixture.userId()));
            assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.idempotency_records WHERE scope=? AND request_key=?", scope, key));
            var first = commands.cancel(fixture.bookingId(), 0, "  Xe bận  ", key, fixture.userId());
            var replay = commands.cancel(fixture.bookingId(), 0, "Xe bận", key, fixture.userId());

            assertEquals(first.body(), replay.body());
            assertTrue(replay.replayed());
            assertEquals("CANCELLED", status(db, fixture.bookingId()));
            assertEquals("Xe bận", db.queryForObject("SELECT status_reason FROM dbo.bookings WHERE id=?", String.class,
                    fixture.bookingId()));
            assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.bookings WHERE slot_id=? AND status IN ('CONFIRMED','CHECKED_IN','COMPLETED')",
                    fixture.slotId()));
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.audit_logs WHERE entity_type='BOOKING' AND entity_id=? AND action='BOOKING_CANCELLED'",
                    fixture.bookingId()));
        } finally {
            cleanupManagement(db, fixture, scope, key);
            OnlineCheckInIT.cleanup(db, fixture);
        }
    }

    @Test void noShowCanOnlyRunAfterSlotEndAndUsesFixedReason() {
        DriverManagerDataSource source = dataSource();
        JdbcTemplate db = new JdbcTemplate(source);
        String token = token();
        var fixture = OnlineCheckInIT.createFixture(db, token);
        String key = "no-show-" + token;
        String scope = "repair.booking.no-show:actor:" + fixture.userId();
        try {
            var beforeEnd = commands(db, source, Clock.fixed(Instant.parse("2020-01-01T01:59:59Z"), ZoneOffset.UTC));
            assertThrows(StaffBookingCommands.NoShowTooEarly.class,
                    () -> beforeEnd.noShow(fixture.bookingId(), 0, key, fixture.userId()));
            assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.idempotency_records WHERE scope=? AND request_key=?", scope, key));
            assertEquals("CONFIRMED", status(db, fixture.bookingId()));

            var afterEnd = commands(db, source, Clock.fixed(Instant.parse("2020-01-01T02:00:01Z"), ZoneOffset.UTC));
            var first = afterEnd.noShow(fixture.bookingId(), 0, key, fixture.userId());
            var replay = afterEnd.noShow(fixture.bookingId(), 0, key, fixture.userId());

            assertEquals(first.body(), replay.body());
            assertTrue(replay.replayed());
            assertEquals("NO_SHOW", status(db, fixture.bookingId()));
            assertEquals("Khách không đến", db.queryForObject("SELECT status_reason FROM dbo.bookings WHERE id=?",
                    String.class, fixture.bookingId()));
            assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.bookings WHERE slot_id=? AND status IN ('CONFIRMED','CHECKED_IN','COMPLETED')",
                    fixture.slotId()));
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.audit_logs WHERE entity_type='BOOKING' AND entity_id=? AND action='BOOKING_NO_SHOW'",
                    fixture.bookingId()));
        } finally {
            cleanupManagement(db, fixture, scope, key);
            OnlineCheckInIT.cleanup(db, fixture);
        }
    }

    @Test void twoIndependentMovesContendForOnePlace() throws Exception {
        var source = dataSource();
        var db = new JdbcTemplate(source);
        var first = OnlineCheckInIT.createFixture(db, token(), OffsetDateTime.parse("2031-01-06T08:00:00+07:00"));
        var second = OnlineCheckInIT.createFixture(db, token(), OffsetDateTime.parse("2031-01-06T09:00:00+07:00"));
        long target = db.queryForObject("""
                INSERT dbo.appointment_slots(starts_at,ends_at,vehicle_type,capacity,closed)
                OUTPUT INSERTED.id VALUES(?,?,'CAR',1,0)
                """, Long.class, OffsetDateTime.parse("2031-01-07T10:00:00+07:00"),
                OffsetDateTime.parse("2031-01-07T11:00:00+07:00"));
        Clock clock = Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC);
        String key = "move-race";
        try {
            var commands = commands(db, source, clock);
            var outcomes = race(
                    () -> commands.reschedule(first.bookingId(), target, 0, null, key, first.userId()),
                    () -> commands.reschedule(second.bookingId(), target, 0, null, key, second.userId()));
            assertEquals(1, outcomes.stream().filter(IdempotencyExecutor.Result.class::isInstance).count());
            assertEquals(1, outcomes.stream().filter(StaffBookingCommands.SlotFull.class::isInstance).count());
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.bookings WHERE slot_id=? AND status='CONFIRMED'", target));
            assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.bookings WHERE id IN (?,?) AND version=0 AND slot_id IN (?,?)",
                    first.bookingId(), second.bookingId(), first.slotId(), second.slotId()));
        } finally {
            for (var fixture : java.util.List.of(first, second)) {
                cleanupManagement(db, fixture, "repair.booking.reschedule:actor:" + fixture.userId(), key);
                OnlineCheckInIT.cleanup(db, fixture);
            }
            db.update("DELETE FROM dbo.appointment_slots WHERE id=?", target);
        }
    }

    @Test void checkInAndCancelCannotBothCommit() throws Exception {
        var source = dataSource();
        var db = new JdbcTemplate(source);
        var fixture = OnlineCheckInIT.createFixture(db, token());
        String key = "check-in-race";
        Clock clock = Clock.fixed(Instant.parse("2020-01-01T02:01:00Z"), ZoneOffset.UTC);
        try {
            var commands = commands(db, source, clock);
            var intake = new VehicleIntakeService(new JdbcBookingStore(db), new JdbcBookingSlotRepository(db),
                    new JdbcRepairOrderStore(db), new SqlServerWriteTransactions(new DataSourceTransactionManager(source), db), clock);
            var outcomes = race(
                    () -> commands.cancel(fixture.bookingId(), 0, "Khách bận", key, fixture.userId()),
                    () -> intake.checkIn(fixture.bookingId(), 0, null, null, null, fixture.userId()));
            if ("CANCELLED".equals(status(db, fixture.bookingId()))) {
                assertInstanceOf(IdempotencyExecutor.Result.class, outcomes.getFirst());
                assertInstanceOf(VehicleIntakeService.BookingStateConflict.class, outcomes.getLast());
                assertEquals(0, count(db, "SELECT COUNT(*) FROM dbo.repair_orders WHERE booking_id=?", fixture.bookingId()));
            } else {
                assertEquals("CHECKED_IN", status(db, fixture.bookingId()));
                assertInstanceOf(StaffBookingCommands.BookingStateConflict.class, outcomes.getFirst());
                assertInstanceOf(VehicleIntakeService.CheckInResult.class, outcomes.getLast());
                assertEquals(1, count(db, "SELECT COUNT(*) FROM dbo.repair_orders WHERE booking_id=?", fixture.bookingId()));
            }
        } finally {
            cleanupManagement(db, fixture, "repair.booking.cancel:actor:" + fixture.userId(), key);
            OnlineCheckInIT.cleanup(db, fixture);
        }
    }

    private static java.util.List<Object> race(Callable<?> first, Callable<?> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        try {
            var left = pool.submit(() -> runAtBarrier(ready, first));
            var right = pool.submit(() -> runAtBarrier(ready, second));
            return java.util.List.of(left.get(20, TimeUnit.SECONDS), right.get(20, TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
    }

    private static Object runAtBarrier(CountDownLatch ready, Callable<?> work) throws Exception {
        ready.countDown();
        if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
        try { return work.call(); } catch (RuntimeException failure) { return failure; }
    }

    private static StaffBookingCommands commands(JdbcTemplate db, DriverManagerDataSource source, Clock clock) {
        var objectMapper = new ObjectMapper().findAndRegisterModules();
        var transactions = new SqlServerWriteTransactions(new DataSourceTransactionManager(source), db);
        var idempotency = new IdempotencyExecutor(new JdbcIdempotencyStore(db), transactions, objectMapper, clock);
        return new StaffBookingCommands(new JdbcBookingStore(db), new JdbcBookingSlotRepository(db),
                idempotency, new JdbcAuditWriter(db, objectMapper), clock);
    }

    private static void cleanupManagement(JdbcTemplate db, OnlineCheckInIT.Fixture fixture, String scope, String key) {
        db.update("DELETE FROM dbo.audit_logs WHERE actor_user_id=? AND entity_type='BOOKING' AND entity_id=?",
                fixture.userId(), fixture.bookingId());
        db.update("DELETE FROM dbo.idempotency_records WHERE scope=? AND request_key=?", scope, key);
    }

    private static String status(JdbcTemplate db, long bookingId) {
        return db.queryForObject("SELECT status FROM dbo.bookings WHERE id=?", String.class, bookingId);
    }

    private static int count(JdbcTemplate db, String sql, Object... parameters) {
        return db.queryForObject(sql, Integer.class, parameters);
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private static DriverManagerDataSource dataSource() {
        var source = new DriverManagerDataSource();
        source.setUrl(url);
        source.setConnectionProperties(credentials);
        return source;
    }
}
