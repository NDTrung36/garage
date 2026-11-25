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

    @Test
    void checksDuplicatePlateBeforeZeroCapacityAndRetriesBookingCodeCollision() {
        var idem = mock(IdempotencyExecutor.class);
        var slots = mock(BookingSlotRepository.class);
        var catalog = mock(BookingServiceCatalog.class);
        var customers = mock(CustomerVehicleOnboarding.class);
        var db = mock(JdbcTemplate.class);
        var lockedZeroSlot = new BookingSlotRepository.LockedSlot(
                77L, "CAR", java.time.OffsetDateTime.parse("2031-01-06T10:00:00+07:00"),
                java.time.OffsetDateTime.parse("2031-01-06T11:00:00+07:00"),
                0, 0, false, 60, 14);
        when(slots.lockForBooking(77L)).thenReturn(lockedZeroSlot);
        when(slots.plateAlreadyBooked(77L, "30A12345")).thenReturn(true);
        when(idem.executeWithHash(eq("public.booking.create"), eq(KEY), anyString(),
                eq(GuestBookingService.BookingResult.class), any()))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    var supplier = (java.util.function.Supplier<IdempotencyExecutor.Response<GuestBookingService.BookingResult>>) inv.getArgument(4);
                    return new IdempotencyExecutor.Result<>(201, supplier.get().body(), false);
                });

        var svc = new GuestBookingService(db, idem, slots, catalog, customers,
                Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC));
        assertThrows(GuestBookingService.BookingConflictException.class, () -> svc.create(request(), KEY));

        // Now simulate booking code collision on first attempt, then success on second attempt
        var openSlot = new BookingSlotRepository.LockedSlot(
                77L, "CAR", java.time.OffsetDateTime.parse("2031-01-06T10:00:00+07:00"),
                java.time.OffsetDateTime.parse("2031-01-06T11:00:00+07:00"),
                2, 0, false, 60, 14);
        when(slots.lockForBooking(77L)).thenReturn(openSlot);
        when(slots.plateAlreadyBooked(77L, "30A12345")).thenReturn(false);
        when(catalog.activeForBooking(List.of(1L), "CAR"))
                .thenReturn(List.of(new BookingServiceCatalog.ServiceSnapshot(1L, "Thay dầu", 120_000)));
        var onboarded = new CustomerVehicleOnboarding.OnboardedVehicle(10L, 20L,
                vn.garage.customer.domain.ContactAndVehicle.from("Nguyễn Văn An", "+84912345678", "CAR", "30A-12345", null, null));
        when(customers.obtain(any())).thenReturn(onboarded);
        when(db.queryForObject(anyString(), eq(Long.class), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("Violation of UNIQUE KEY constraint 'UX_bookings_code'"))
                .thenReturn(99L);

        var created = svc.create(request(), KEY);
        assertEquals("CONFIRMED", created.status());
        verify(idem, times(3)).executeWithHash(eq("public.booking.create"), eq(KEY), anyString(),
                eq(GuestBookingService.BookingResult.class), any());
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
