package vn.garage.repair.domain;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface BookingNotificationStore {
    void enqueue(long bookingId, BookingNotificationChannel channel, long bookingVersion,
                 OffsetDateTime slotStartsAt, OffsetDateTime now, OffsetDateTime expiresAt);

    Optional<Notification> claimNext(Set<BookingNotificationChannel> enabledChannels,
                                     OffsetDateTime now, OffsetDateTime leaseUntil);

    void expireDue(OffsetDateTime now);

    boolean markAccepted(UUID leaseToken, String providerMessageId, String resultCode, OffsetDateTime now);

    boolean markRetry(UUID leaseToken, String resultCode, OffsetDateTime nextAttemptAt, OffsetDateTime now);

    boolean markFailed(UUID leaseToken, String resultCode, OffsetDateTime now);

    boolean markUnknown(UUID leaseToken, String resultCode, OffsetDateTime now);

    record Notification(long bookingId, UUID requestId, BookingNotificationChannel channel, int attemptCount,
                        UUID leaseToken, String bookingCode, String phone,
                        OffsetDateTime slotStartsAt, OffsetDateTime expiresAt) { }
}
