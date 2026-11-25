package vn.garage.repair.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.BookingNotificationStore;
import vn.garage.repair.infrastructure.BookingNotificationConfiguration;
import vn.garage.support.transaction.SqlServerWriteTransactions;

class BookingNotificationDispatcherTest {
    @Test
    void retriesTransportFailureWithSameLeaseRecordAndProviderRequestId() {
        var now = Instant.parse("2031-01-06T01:00:00Z");
        var store = mock(BookingNotificationStore.class);
        var sender = mock(BookingNotificationSender.class);
        var writes = mock(SqlServerWriteTransactions.class);
        doAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get())
                .when(writes).execute(any());
        UUID token = UUID.randomUUID();
        var notification = new BookingNotificationStore.Notification(4, UUID.randomUUID(),
                BookingNotificationChannel.SMS, 1, token, "BK-23456789ABCD", "+84912345678",
                OffsetDateTime.parse("2031-01-06T09:00:00+07:00"),
                OffsetDateTime.parse("2031-01-06T09:15:00+07:00"));
        when(store.claimNext(anySet(), any(), any()))
                .thenReturn(Optional.of(notification))
                .thenReturn(Optional.empty());
        when(sender.send(notification)).thenReturn(new BookingNotificationSender.SendResult(
                BookingNotificationSender.Outcome.RETRY, "PROVIDER_UNAVAILABLE", null));
        var configuration = mock(BookingNotificationConfiguration.class);
        when(configuration.availableChannels()).thenReturn(java.util.List.of(BookingNotificationChannel.SMS));
        var dispatcher = new BookingNotificationDispatcher(store, sender, configuration, writes,
                Clock.fixed(now, ZoneOffset.UTC));

        assertEquals(1, dispatcher.dispatchBatch());

        verify(store).markRetry(token, "PROVIDER_UNAVAILABLE",
                OffsetDateTime.ofInstant(now.plusSeconds(15), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        verify(writes, org.mockito.Mockito.times(4)).execute(any());
    }
}
