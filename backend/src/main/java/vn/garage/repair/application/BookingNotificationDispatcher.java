package vn.garage.repair.application;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.BookingNotificationStore;
import vn.garage.repair.infrastructure.BookingNotificationConfiguration;
import vn.garage.support.transaction.SqlServerWriteTransactions;

@Service
public class BookingNotificationDispatcher {
    private static final Duration LEASE = Duration.ofSeconds(30);
    private final BookingNotificationStore notifications;
    private final BookingNotificationSender sender;
    private final BookingNotificationConfiguration configuration;
    private final SqlServerWriteTransactions writes;
    private final Clock clock;

    public BookingNotificationDispatcher(BookingNotificationStore notifications, BookingNotificationSender sender,
            BookingNotificationConfiguration configuration, SqlServerWriteTransactions writes, Clock clock) {
        this.notifications = notifications;
        this.sender = sender;
        this.configuration = configuration;
        this.writes = writes;
        this.clock = clock;
    }

    public int dispatchBatch() {
        OffsetDateTime now = now();
        writes.execute(() -> {
            notifications.expireDue(now);
            return null;
        });
        var enabled = java.util.Set.copyOf(configuration.availableChannels());
        int processed = 0;
        while (processed < 5 && !enabled.isEmpty()) {
            OffsetDateTime claimTime = now();
            var claim = writes.execute(() -> notifications.claimNext(enabled, claimTime, claimTime.plus(LEASE)));
            if (claim.isEmpty()) break;
            var notification = claim.get();
            BookingNotificationSender.SendResult result;
            try {
                result = sender.send(notification);
            } catch (RuntimeException failure) {
                result = new BookingNotificationSender.SendResult(
                        BookingNotificationSender.Outcome.RETRY, "SENDER_UNAVAILABLE", null);
            }
            finish(notification, result == null
                    ? new BookingNotificationSender.SendResult(
                            BookingNotificationSender.Outcome.RETRY, "INVALID_SENDER_RESPONSE", null)
                    : result);
            processed++;
        }
        return processed;
    }

    private void finish(BookingNotificationStore.Notification notification,
                        BookingNotificationSender.SendResult result) {
        OffsetDateTime now = now();
        writes.execute(() -> {
            switch (result.outcome()) {
                case ACCEPTED -> notifications.markAccepted(notification.leaseToken(),
                        safeProviderId(result.providerMessageId()), result.resultCode(), now);
                case FAILED -> notifications.markFailed(notification.leaseToken(), result.resultCode(), now);
                case UNKNOWN -> notifications.markUnknown(notification.leaseToken(), result.resultCode(), now);
                case RETRY -> retryOrFinish(notification, result.resultCode(), now);
            }
            return null;
        });
    }

    private void retryOrFinish(BookingNotificationStore.Notification notification, String resultCode,
                               OffsetDateTime now) {
        if (notification.attemptCount() >= 3) {
            notifications.markUnknown(notification.leaseToken(), resultCode, now);
            return;
        }
        Duration delay = notification.attemptCount() == 1 ? Duration.ofSeconds(15) : Duration.ofSeconds(60);
        OffsetDateTime nextAttempt = now.plus(delay);
        if (!nextAttempt.isBefore(notification.slotStartsAt())) {
            notifications.markUnknown(notification.leaseToken(), "RETRY_WINDOW_CLOSED", now);
            return;
        }
        notifications.markRetry(notification.leaseToken(), resultCode, nextAttempt, now);
    }

    private static String safeProviderId(String providerId) {
        if (providerId == null || providerId.isBlank() || providerId.length() > 100
                || !providerId.matches("[A-Za-z0-9_-]+")) return null;
        return providerId;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
    }
}
