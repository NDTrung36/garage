package vn.garage.repair.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.BookingNotificationStore;

@Repository
public class JdbcBookingNotificationStore implements BookingNotificationStore {
    private final JdbcTemplate db;

    public JdbcBookingNotificationStore(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void enqueue(long bookingId, BookingNotificationChannel channel, long bookingVersion,
                        OffsetDateTime slotStartsAt, OffsetDateTime now, OffsetDateTime expiresAt) {
        db.update("""
                INSERT dbo.booking_notifications(booking_id,request_id,channel,booking_version,status,
                    attempt_count,slot_starts_at,next_attempt_at,expires_at,created_at,updated_at)
                VALUES(?,?,?,?,'PENDING',0,?,?,?,?,?)
                """, bookingId, UUID.randomUUID(), channel.name(), bookingVersion,
                slotStartsAt, now, expiresAt, now, now);
    }

    @Override
    public Optional<Notification> claimNext(Set<BookingNotificationChannel> enabledChannels,
                                            OffsetDateTime now, OffsetDateTime leaseUntil) {
        for (int checked = 0; checked < 20; checked++) {
            var args = new java.util.ArrayList<Object>();
            args.add(now);
            args.add(now);
            args.add(now);
            enabledChannels.forEach(c -> args.add(c.name()));
            args.add(now);

            String sql = """
                    SELECT TOP (1) n.booking_id
                    FROM dbo.booking_notifications n
                    WHERE n.status IN ('PENDING','RETRY','PROCESSING')
                      AND ((n.status='PROCESSING' AND n.lease_until<=?)
                           OR (n.status IN ('PENDING','RETRY') AND n.next_attempt_at<=?))
                      AND (n.expires_at<=? OR n.channel IN (%s))
                    ORDER BY CASE WHEN n.expires_at<=? THEN 0 ELSE 1 END,
                             n.next_attempt_at,n.booking_id
                    """.formatted(channelMarkers(enabledChannels.size()));

            List<Long> candidates = db.query(sql, (rs, row) -> rs.getLong(1), args.toArray());
            if (candidates.isEmpty()) return Optional.empty();
            long bookingId = candidates.getFirst();

            var bookingRows = db.query("""
                    SELECT id,status,source,version,code,contact_name_snapshot,contact_phone_snapshot
                    FROM dbo.bookings WITH (UPDLOCK,HOLDLOCK,INDEX(PK_bookings)) WHERE id=?
                    """, (rs, row) -> new BookingRow(rs.getString("status"), rs.getString("source"),
                    rs.getLong("version"), rs.getString("code"), rs.getString("contact_name_snapshot"),
                    rs.getString("contact_phone_snapshot")), bookingId);
            var notificationRows = db.query("""
                    SELECT request_id,channel,booking_version,slot_starts_at,status,attempt_count,
                           lease_until,lease_token,next_attempt_at,expires_at
                    FROM dbo.booking_notifications WITH (UPDLOCK,HOLDLOCK)
                    WHERE booking_id=?
                    """, (rs, row) -> new NotificationRow(rs.getObject("request_id", UUID.class),
                    BookingNotificationChannel.valueOf(rs.getString("channel")), rs.getLong("booking_version"),
                    rs.getObject("slot_starts_at", OffsetDateTime.class), rs.getString("status"),
                    rs.getInt("attempt_count"), rs.getObject("lease_until", OffsetDateTime.class),
                    rs.getObject("lease_token", UUID.class), rs.getObject("next_attempt_at", OffsetDateTime.class),
                    rs.getObject("expires_at", OffsetDateTime.class)), bookingId);
            if (bookingRows.isEmpty() || notificationRows.isEmpty()) continue;
            BookingRow booking = bookingRows.getFirst();
            NotificationRow notification = notificationRows.getFirst();
            if (notification.status().equals("PROCESSING") && notification.leaseUntil().isAfter(now)) continue;
            boolean uncertain = notification.attemptCount() > 0;
            boolean expired = !notification.expiresAt().isAfter(now);
            boolean staleBooking = !booking.source().equals("ONLINE") || !booking.status().equals("CONFIRMED")
                    || booking.version() != notification.bookingVersion()
                    || !bookingSlotMatches(bookingId, notification.slotStartsAt());
            if (expired || staleBooking) {
                if (notification.status().equals("PROCESSING") || uncertain) {
                    markTerminal(bookingId, "UNKNOWN", expired ? "EXPIRED_AFTER_ATTEMPT" : "BOOKING_CHANGED", now);
                } else {
                    markTerminal(bookingId, "SKIPPED", expired ? "EXPIRED" : "BOOKING_CHANGED", now);
                }
                continue;
            }
            if (notification.attemptCount() >= 3) {
                markTerminal(bookingId, "UNKNOWN", "ATTEMPTS_EXHAUSTED", now);
                continue;
            }
            if (!enabledChannels.contains(notification.channel())
                    || !notification.nextAttemptAt().isBefore(now) && !notification.nextAttemptAt().isEqual(now)) {
                continue;
            }
            UUID token = UUID.randomUUID();
            int updated = db.update("""
                    UPDATE dbo.booking_notifications
                    SET status='PROCESSING',attempt_count=attempt_count+1,lease_token=?,lease_until=?,updated_at=?
                    WHERE booking_id=? AND status=? AND attempt_count=?
                    """, token, leaseUntil, now, bookingId, notification.status(), notification.attemptCount());
            if (updated == 1) {
                return Optional.of(new Notification(bookingId, notification.requestId(), notification.channel(),
                        notification.attemptCount() + 1, token, booking.code(), booking.contactName(),
                        booking.phone(), notification.slotStartsAt()));
            }
        }
        return Optional.empty();
    }

    @Override
    public void expireDue(OffsetDateTime now) {
        db.update("""
                UPDATE dbo.booking_notifications SET status=CASE WHEN attempt_count=0 THEN 'SKIPPED' ELSE 'UNKNOWN' END,
                    result_code=CASE WHEN attempt_count=0 THEN 'EXPIRED' ELSE 'EXPIRED_AFTER_ATTEMPT' END,
                    lease_until=NULL,lease_token=NULL,updated_at=?
                WHERE status IN ('PENDING','RETRY') AND expires_at<=?
                """, now, now);
        db.update("""
                UPDATE dbo.booking_notifications SET status='UNKNOWN',result_code='EXPIRED_AFTER_ATTEMPT',
                    lease_until=NULL,lease_token=NULL,updated_at=?
                WHERE status='PROCESSING' AND lease_until<=? AND expires_at<=?
                """, now, now, now);
    }

    @Override
    public boolean markAccepted(UUID leaseToken, String providerMessageId, String resultCode, OffsetDateTime now) {
        return finish(leaseToken, "ACCEPTED", providerMessageId, resultCode, null, now);
    }

    @Override
    public boolean markRetry(UUID leaseToken, String resultCode, OffsetDateTime nextAttemptAt, OffsetDateTime now) {
        return finish(leaseToken, "RETRY", null, resultCode, nextAttemptAt, now);
    }

    @Override
    public boolean markFailed(UUID leaseToken, String resultCode, OffsetDateTime now) {
        return finish(leaseToken, "FAILED", null, resultCode, null, now);
    }

    @Override
    public boolean markUnknown(UUID leaseToken, String resultCode, OffsetDateTime now) {
        return finish(leaseToken, "UNKNOWN", null, resultCode, null, now);
    }

    private boolean finish(UUID token, String status, String providerId, String code,
                           OffsetDateTime nextAttemptAt, OffsetDateTime now) {
        return db.update("""
                UPDATE dbo.booking_notifications
                SET status=?,provider_message_id=?,result_code=?,next_attempt_at=COALESCE(?,next_attempt_at),
                    lease_until=NULL,lease_token=NULL,updated_at=?
                WHERE lease_token=? AND status='PROCESSING'
                """, status, providerId, code, nextAttemptAt, now, token) == 1;
    }

    private void markTerminal(long bookingId, String status, String reason, OffsetDateTime now) {
        db.update("""
                UPDATE dbo.booking_notifications SET status=?,result_code=?,lease_until=NULL,lease_token=NULL,
                    updated_at=? WHERE booking_id=?
                """, status, reason, now, bookingId);
    }

    private boolean bookingSlotMatches(long bookingId, OffsetDateTime slotStartsAt) {
        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM dbo.bookings b JOIN dbo.appointment_slots s ON s.id=b.slot_id
                WHERE b.id=? AND s.starts_at=?
                """, Integer.class, bookingId, slotStartsAt);
        return count != null && count == 1;
    }

    private static String channelMarkers(int size) {
        return size == 0 ? "'__NONE__'" : String.join(",", java.util.Collections.nCopies(size, "?"));
    }

    private static Object[] channelArguments(Set<BookingNotificationChannel> enabled, OffsetDateTime now) {
        var values = new java.util.ArrayList<Object>();
        values.add(now);
        values.add(now);
        values.add(now);
        enabled.forEach(channel -> values.add(channel.name()));
        values.add(now);
        return values.toArray();
    }

    private record BookingRow(String status, String source, long version, String code,
                              String contactName, String phone) { }
    private record NotificationRow(UUID requestId, BookingNotificationChannel channel, long bookingVersion,
                                   OffsetDateTime slotStartsAt, String status, int attemptCount,
                                   OffsetDateTime leaseUntil, UUID leaseToken, OffsetDateTime nextAttemptAt,
                                   OffsetDateTime expiresAt) { }
}
