package vn.garage.repair.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.garage.catalog.application.BookingServiceCatalog;
import vn.garage.customer.application.CustomerVehicleOnboarding;
import vn.garage.repair.domain.BookingSlotRepository;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.GuestBookingRequest;
import vn.garage.support.idempotency.IdempotencyExecutor;

class GuestBookingServiceTest {
    private static final String KEY = "123e4567-e89b-12d3-a456-426614174000";

    @Test
    void delegatesReplayToSharedExecutorWithoutRecheckingBooking() {
        var request = request();
        String hash = IdempotencyExecutor.hash(new ObjectMapper(), legacyPayload());
        var idem = mock(IdempotencyExecutor.class);
        var result = new GuestBookingService.BookingResult("BK-23456789ABCD", "CONFIRMED",
                "2031-01-06T09:00:00+07:00", "2031-01-06T10:00:00+07:00", "CAR",
                List.of(new GuestBookingService.BookedService("Thay dầu", 120_000)), 120_000);
        doReturn(new IdempotencyExecutor.Result<>(201, result, true)).when(idem)
                .executeWithHash(eq("public.booking.create"), eq(KEY), eq(hash),
                        eq(GuestBookingService.BookingResult.class), any());
        var slots = mock(BookingSlotRepository.class);
        var catalog = mock(BookingServiceCatalog.class);
        var customers = mock(CustomerVehicleOnboarding.class);

        var actual = service(idem, slots, catalog, customers).create(request, KEY);

        assertEquals(result, actual);
        verifyNoInteractions(slots, catalog, customers);
        verify(idem).executeWithHash(eq("public.booking.create"), eq(KEY), eq(hash),
                eq(GuestBookingService.BookingResult.class), any());
    }

    @Test
    void notificationChoiceChangesTheIdempotencyFingerprint() {
        var mapper = new ObjectMapper();
        var noNotification = request();
        var withSms = GuestBookingRequest.create("Nguyễn Văn An", "0912345678", "CAR", "30A-12345",
                null, null, List.of(1L), 77, null, BookingNotificationChannel.SMS);
        var idempotency = mock(IdempotencyExecutor.class);
        when(idempotency.executeWithHash(eq("public.booking.create"), eq(KEY), anyString(),
                eq(GuestBookingService.BookingResult.class), any()))
                .thenReturn(new IdempotencyExecutor.Result<>(201,
                        new GuestBookingService.BookingResult("BK-23456789ABCD", "CONFIRMED",
                                "2031-01-06T09:00:00+07:00", "2031-01-06T10:00:00+07:00", "CAR", List.of(), 0), false));

        var service = service(idempotency, mock(BookingSlotRepository.class),
                mock(BookingServiceCatalog.class), mock(CustomerVehicleOnboarding.class));
        service.create(noNotification, KEY);
        service.create(withSms, KEY);

        var hashes = mockingDetails(idempotency).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("executeWithHash"))
                .map(invocation -> (String) invocation.getArgument(2)).toList();
        assertEquals(2, hashes.size());
        assertNotEquals(hashes.get(0), hashes.get(1));
        assertEquals(IdempotencyExecutor.hash(mapper, legacyPayload()), hashes.get(0));
    }

    @Test
    void rejectsReuseOfKeyForDifferentPayloadThroughSharedConflict() {
        var idem = mock(IdempotencyExecutor.class);
        when(idem.executeWithHash(eq("public.booking.create"), eq(KEY), anyString(),
                eq(GuestBookingService.BookingResult.class), any()))
                .thenThrow(new IdempotencyExecutor.IdempotencyConflictException());

        assertThrows(GuestBookingService.IdempotencyConflictException.class,
                () -> service(idem, mock(BookingSlotRepository.class), mock(BookingServiceCatalog.class),
                        mock(CustomerVehicleOnboarding.class)).create(request(), KEY));
    }

    private static GuestBookingService service(IdempotencyExecutor idempotency, BookingSlotRepository slots,
            BookingServiceCatalog catalog, CustomerVehicleOnboarding customers) {
        return new GuestBookingService(mock(JdbcTemplate.class), idempotency, slots, catalog, customers,
                Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC));
    }

    private static GuestBookingRequest request() {
        return GuestBookingRequest.create("Nguyễn Văn An", "0912345678", "CAR", "30A-12345",
                null, null, List.of(1L), 77, null);
    }

    private static LegacyBookingPayload legacyPayload() {
        var request = request();
        return new LegacyBookingPayload(request.fullName(), request.phoneE164(), request.vehicleType(),
                request.plateDisplay(), request.plateNormalized(), request.brand(), request.model(),
                request.serviceIds(), request.slotId(), request.note());
    }

    private record LegacyBookingPayload(String fullName, String phoneE164, String vehicleType,
            String plateDisplay, String plateNormalized, String brand, String model,
            List<Long> serviceIds, long slotId, String note) { }
}
