package vn.garage.repair.api;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.sql.SQLTransientConnectionException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.CannotCreateTransactionException;
import vn.garage.identity.infrastructure.SecurityConfiguration;
import vn.garage.identity.infrastructure.SessionValidityService;
import vn.garage.repair.application.GuestBookingService;
import vn.garage.repair.application.PublicBookingLookup;
import vn.garage.repair.application.SlotGenerator;
import vn.garage.repair.domain.GuestBookingRequest;
import vn.garage.repair.infrastructure.BookingNotificationConfiguration;
import vn.garage.repair.domain.BookingNotificationChannel;

@WebMvcTest({PublicBookingController.class, PublicSlotsController.class})
@Import({SecurityConfiguration.class, PublicBookingErrors.class, RepairErrors.class, ScheduleErrors.class, PublicBookingApiTest.ClockConfig.class})
class PublicBookingApiTest {
    private static final String BOOKING_KEY = "123e4567-e89b-12d3-a456-426614174000";

    @Autowired MockMvc mvc;
    @MockitoBean GuestBookingService bookings;
    @MockitoBean PublicBookingLookup lookups;
    @MockitoBean SlotGenerator slots;
    @MockitoBean SessionValidityService validity;
    @MockitoBean BookingNotificationConfiguration notificationConfiguration;

    @Test @WithAnonymousUser void guestCanBookWithoutLoginOrCsrfAndGetsOnlyPublicResult() throws Exception {
        when(bookings.create(any(GuestBookingRequest.class), eq(BOOKING_KEY)))
                .thenReturn(new GuestBookingService.BookingResult("BK-23456789ABCD", "CONFIRMED",
                        "2031-01-06T09:00:00+07:00", "2031-01-06T10:00:00+07:00", "MOTORBIKE",
                        List.of(new GuestBookingService.BookedService("Thay dầu", 120_000)), 120_000));
        mvc.perform(validBooking().header("Idempotency-Key", BOOKING_KEY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.bookingCode").value("BK-23456789ABCD"))
                .andExpect(jsonPath("$.referenceTotal").value(120000)).andExpect(jsonPath("$.customerId").doesNotExist());
    }

    @Test @WithAnonymousUser void rejectsMalformedKeysBeforeCreatingBooking() throws Exception {
        for (String key : List.of("abc", "1-1-1-1-1", BOOKING_KEY + "0")) {
            mvc.perform(validBooking().header("Idempotency-Key", key))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));
        }
        mvc.perform(validBooking()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        verifyNoInteractions(bookings);
    }

    @Test @WithAnonymousUser void exposesOnlyConfiguredNotificationChannelsAndRejectsUnknownChannel() throws Exception {
        when(notificationConfiguration.availableChannels()).thenReturn(List.of(BookingNotificationChannel.SMS));
        mvc.perform(get("/api/public/booking-notification-channels"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.channels[0]").value("SMS"))
                .andExpect(jsonPath("$.channels[1]").doesNotExist());

        mvc.perform(post("/api/public/bookings").header("Idempotency-Key", BOOKING_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"contact":{"fullName":"Nguyễn Văn An","phone":"0912345678"},
                                 "vehicle":{"type":"MOTORBIKE","plateNumber":"59A1-123.45"},
                                 "serviceIds":["7"],"slotId":"2","notificationChannel":"EMAIL"}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_NOTIFICATION_CHANNEL"));
        // Disabled channel (ZALO not in availableChannels=[SMS]) must also be rejected before booking
        mvc.perform(post("/api/public/bookings").header("Idempotency-Key", BOOKING_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"contact":{"fullName":"Nguyễn Văn An","phone":"0912345678"},
                                 "vehicle":{"type":"MOTORBIKE","plateNumber":"59A1-123.45"},
                                 "serviceIds":["7"],"slotId":"2","notificationChannel":"ZALO"}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_NOTIFICATION_CHANNEL"));
        verifyNoInteractions(bookings);
    }

    @Test @WithAnonymousUser void transactionOpenFailureReturns503ForBothPublicCommands() throws Exception {
        var failure = new CannotCreateTransactionException("Cannot open transaction",
                new SQLTransientConnectionException("Connection pool timeout"));
        when(bookings.create(any(GuestBookingRequest.class), eq(BOOKING_KEY))).thenThrow(failure);
        when(lookups.lookup("0912345678", null, 0, 20)).thenThrow(failure);

        mvc.perform(validBooking().header("Idempotency-Key", BOOKING_KEY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        mvc.perform(post("/api/public/lookups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    @Test @WithAnonymousUser void slotScheduleUnavailableKeepsItsRetryAfterHeader() throws Exception {
        LocalDate date = LocalDate.of(2031, 1, 6);
        when(slots.availability(date, "CAR"))
                .thenThrow(new SlotGenerator.ScheduleException(503, "SLOT_SCHEDULE_UNAVAILABLE"));

        mvc.perform(get("/api/public/slots").param("date", date.toString()).param("vehicleType", "CAR"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.code").value("SLOT_SCHEDULE_UNAVAILABLE"));
    }

    @Test @WithAnonymousUser void lookupIsGuestAccessibleAndNeverCached() throws Exception {
        when(lookups.lookup("0912345678", null, 0, 20)).thenReturn(
                new PublicBookingLookup.LookupPage(List.of(), 0, 20, 0, 0));
        mvc.perform(post("/api/public/lookups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test @WithAnonymousUser void lookupReturnsProjectedInvoiceFields() throws Exception {
        when(lookups.lookup(null, "BK-23456789ABCD", 0, 20)).thenReturn(
                new PublicBookingLookup.LookupPage(List.of(
                        new PublicBookingLookup.LookupItem("BK-23456789ABCD", "2031-01-01T08:00:00Z",
                                null, null, "CAR", "***-**3.45", "COMPLETED",
                                List.of(new PublicBookingLookup.LookupService("Thay nhớt", 150_000)),
                                150_000, 180_000L, "PAID")), 0, 1, 1, 1));

        mvc.perform(post("/api/public/lookups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingCode\":\"BK-23456789ABCD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].bookingCode").value("BK-23456789ABCD"))
                .andExpect(jsonPath("$.items[0].totalAmount").value(180000))
                .andExpect(jsonPath("$.items[0].paymentStatus").value("PAID"));
    }

    @Test @WithAnonymousUser void staffRouteStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/staff/bookings")).andExpect(status().isUnauthorized());
    }

    @Test @WithAnonymousUser void publicBookingErrorsTakePrecedenceOverRepairErrors() throws Exception {
        when(bookings.create(any(GuestBookingRequest.class), eq(BOOKING_KEY)))
                .thenThrow(new IllegalArgumentException("SLOT_UNAVAILABLE"))
                .thenThrow(new IllegalArgumentException("SLOT_FULL"));

        mvc.perform(validBooking().header("Idempotency-Key", BOOKING_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Khung giờ hiện không khả dụng. Vui lòng chọn giờ khác."));
        mvc.perform(validBooking().header("Idempotency-Key", BOOKING_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_FULL"))
                .andExpect(jsonPath("$.message").value("Khung giờ đã hết chỗ. Vui lòng chọn giờ khác."));
    }

    private static MockHttpServletRequestBuilder validBooking() {
        return post("/api/public/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                {"contact":{"fullName":"Nguyễn Văn An","phone":"0912345678"},
                 "vehicle":{"type":"MOTORBIKE","plateNumber":"59A1-123.45"},
                 "serviceIds":["7"],"slotId":"2"}
                """);
    }

    @TestConfiguration static class ClockConfig {
        @Bean Clock testClock() { return Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC); }
    }
}
