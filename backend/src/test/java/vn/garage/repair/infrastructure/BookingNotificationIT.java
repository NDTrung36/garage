package vn.garage.repair.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.support.transaction.SqlServerWriteTransactions;

class BookingNotificationIT {
    private static String url;
    private static Properties credentials;
    private static DriverManagerDataSource source;
    private static JdbcTemplate db;

    @BeforeAll
    static void prepareDedicatedDatabase() throws Exception {
        url = System.getenv("MIGRATION_TEST_URL");
        assertNotNull(url, "Set MIGRATION_TEST_URL to a dedicated SQL Server test database");
        credentials = new Properties();
        String username = System.getenv("MIGRATION_TEST_USERNAME");
        String password = System.getenv("MIGRATION_TEST_PASSWORD");
        if (username != null && !username.isBlank()) credentials.setProperty("user", username);
        if (password != null && !password.isBlank()) credentials.setProperty("password", password);
        source = new DriverManagerDataSource();
        source.setUrl(url);
        source.setConnectionProperties(credentials);
        db = new JdbcTemplate(source);
        assertTrue(db.queryForObject("SELECT DB_NAME()", String.class)
                .matches("garage_migration_test(?:_[a-z0-9]+)?"), "Refusing to use a non-test database");
        Flyway.configure().dataSource(url, username, password).locations("classpath:db/migration")
                .defaultSchema("dbo").cleanDisabled(true).baselineOnMigrate(false)
                .validateOnMigrate(true).load().migrate();
    }

    @Test
    void enqueueJoinsBookingTransactionAndRollsBackWithIt() {
        var fixture = fixture();
        var notifications = new JdbcBookingNotificationStore(db);
        OffsetDateTime now = OffsetDateTime.parse("2031-01-06T08:00:00+07:00");
        var transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        try {
            assertThrows(IllegalStateException.class, () -> transactions.execute(status -> {
                notifications.enqueue(fixture.bookingId(), BookingNotificationChannel.SMS, 0,
                        fixture.startsAt(), now, now.plusMinutes(15));
                throw new IllegalStateException("rollback fixture");
            }));
            assertEquals(0, count("SELECT COUNT(*) FROM dbo.booking_notifications WHERE booking_id=?",
                    fixture.bookingId()));
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    @Timeout(30)
    void concurrentWorkersClaimTheSameBookingOnlyOnce() throws Exception {
        var fixture = fixture();
        var notifications = new JdbcBookingNotificationStore(db);
        OffsetDateTime now = OffsetDateTime.parse("2031-01-06T08:00:00+07:00");
        OffsetDateTime expires = now.plusMinutes(15);
        var writes = writes();
        notifications.enqueue(fixture.bookingId(), BookingNotificationChannel.SMS, 0,
                fixture.startsAt(), now, expires);
        for (String column : List.of("slot_starts_at", "next_attempt_at", "expires_at", "created_at", "updated_at")) {
            OffsetDateTime value = db.queryForObject("SELECT " + column
                    + " FROM dbo.booking_notifications WHERE booking_id=?", OffsetDateTime.class,
                    fixture.bookingId());
            assertEquals(ZoneOffset.UTC, value.getOffset(), column + " must be UTC");
        }
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = List.of(
                    pool.submit(() -> claim(writes, notifications, now, start)),
                    pool.submit(() -> claim(writes, notifications, now, start)));
            start.countDown();
            var first = results.getFirst().get(10, TimeUnit.SECONDS);
            var second = results.getLast().get(10, TimeUnit.SECONDS);
            assertEquals(1L, List.of(first, second).stream().filter(java.util.Optional::isPresent).count());
            assertEquals("PROCESSING", status(fixture.bookingId()));
            assertEquals(1, db.queryForObject("SELECT attempt_count FROM dbo.booking_notifications WHERE booking_id=?",
                    Integer.class, fixture.bookingId()));
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    @Timeout(30)
    void resultCommittedAfterCandidateReadIsPreserved() throws Exception {
        var fixture = fixture();
        var notifications = new JdbcBookingNotificationStore(db);
        var writes = writes();
        var now = OffsetDateTime.parse("2031-01-06T08:00:00Z");
        var channels = Set.of(BookingNotificationChannel.SMS);
        try (var worker = Executors.newSingleThreadExecutor()) {
            notifications.enqueue(fixture.bookingId(), BookingNotificationChannel.SMS, 0,
                    fixture.startsAt(), now, now.plusMinutes(15));
            var first = writes.execute(() -> notifications.claimNext(channels, now, now.plusSeconds(30))).orElseThrow();
            var secondWorkerDb = new JdbcTemplate(source) {
                @Override
                public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
                    var rows = super.query(sql, mapper, args);
                    if (sql.contains("SELECT TOP (1) n.booking_id") && rows.contains(fixture.bookingId())) {
                        try {
                            assertTrue(worker.submit(() -> writes.execute(() -> notifications.markAccepted(
                                    first.leaseToken(), "esms-message", "100", now.plusSeconds(31))))
                                    .get(10, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new AssertionError(e);
                        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                            throw new AssertionError(e);
                        }
                    }
                    return rows;
                }
            };
            var secondWorker = new JdbcBookingNotificationStore(secondWorkerDb);
            assertTrue(writes.execute(() -> secondWorker.claimNext(
                    channels, now.plusSeconds(31), now.plusSeconds(61))).isEmpty());
            assertEquals("ACCEPTED", status(fixture.bookingId()));
            assertEquals(1, count("SELECT attempt_count FROM dbo.booking_notifications WHERE booking_id=?",
                    fixture.bookingId()));
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void expiredLeaseCanBeRecoveredAndOldWorkerCannotUpdateIt() throws Exception {
        var fixture = fixture();
        var notifications = new JdbcBookingNotificationStore(db);
        var writes = writes();
        OffsetDateTime now = OffsetDateTime.parse("2031-01-06T08:00:00+07:00");
        notifications.enqueue(fixture.bookingId(), BookingNotificationChannel.SMS, 0,
                fixture.startsAt(), now, now.plusMinutes(15));
        try {
            var first = claim(writes, notifications, now, new CountDownLatch(0)).orElseThrow();
            var recovered = writes.execute(() -> notifications.claimNext(Set.of(BookingNotificationChannel.SMS),
                    now.plusSeconds(31), now.plusSeconds(61))).orElseThrow();

            assertNotEquals(first.leaseToken(), recovered.leaseToken());
            assertEquals(first.requestId(), recovered.requestId());
            assertFalse(writes.execute(() -> notifications.markAccepted(first.leaseToken(), "old-message", "100",
                    now.plusSeconds(32))));
            assertTrue(writes.execute(() -> notifications.markAccepted(recovered.leaseToken(), "esms-message", "100",
                    now.plusSeconds(32))));
            assertEquals("ACCEPTED", status(fixture.bookingId()));
            assertEquals(2, db.queryForObject("SELECT attempt_count FROM dbo.booking_notifications WHERE booking_id=?",
                    Integer.class, fixture.bookingId()));
        } finally {
            cleanup(fixture);
        }
    }

    @Test
    void changedBookingIsSkippedBeforeTheProviderIsCalled() {
        var fixture = fixture();
        var notifications = new JdbcBookingNotificationStore(db);
        var writes = writes();
        OffsetDateTime now = OffsetDateTime.parse("2031-01-06T08:00:00+07:00");
        notifications.enqueue(fixture.bookingId(), BookingNotificationChannel.SMS, 0,
                fixture.startsAt(), now, now.plusMinutes(15));
        try {
            db.update("UPDATE dbo.bookings SET status='CANCELLED',version=version+1 WHERE id=?", fixture.bookingId());
            assertTrue(writes.execute(() -> notifications.claimNext(Set.of(BookingNotificationChannel.SMS),
                    now, now.plusSeconds(30))).isEmpty());
            assertEquals("SKIPPED", status(fixture.bookingId()));
            assertEquals(0, db.queryForObject("SELECT attempt_count FROM dbo.booking_notifications WHERE booking_id=?",
                    Integer.class, fixture.bookingId()));
        } finally {
            cleanup(fixture);
        }
    }

    private static java.util.Optional<vn.garage.repair.domain.BookingNotificationStore.Notification> claim(
            SqlServerWriteTransactions writes, JdbcBookingNotificationStore notifications,
            OffsetDateTime now, CountDownLatch start) throws InterruptedException {
        start.await();
        return writes.execute(() -> notifications.claimNext(Set.of(BookingNotificationChannel.SMS),
                now, now.plusSeconds(30)));
    }

    private static SqlServerWriteTransactions writes() {
        return new SqlServerWriteTransactions(new DataSourceTransactionManager(source), db);
    }

    private static Fixture fixture() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        OffsetDateTime startsAt = OffsetDateTime.parse("2031-01-06T09:00:00+07:00")
                .plusDays(Math.floorMod(token.hashCode(), 365));
        var created = OnlineCheckInIT.createFixture(db, token, startsAt);
        return new Fixture(created, startsAt);
    }

    private static long count(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private static String status(long bookingId) {
        return db.queryForObject("SELECT status FROM dbo.booking_notifications WHERE booking_id=?",
                String.class, bookingId);
    }

    private static void cleanup(Fixture fixture) {
        db.update("DELETE FROM dbo.booking_notifications WHERE booking_id=?", fixture.booking().bookingId());
        OnlineCheckInIT.cleanup(db, fixture.booking());
    }

    private record Fixture(OnlineCheckInIT.Fixture booking, OffsetDateTime startsAt) {
        long bookingId() { return booking.bookingId(); }
    }
}
