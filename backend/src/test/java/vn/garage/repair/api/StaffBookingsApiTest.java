package vn.garage.repair.api;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.garage.identity.infrastructure.GaragePrincipal;
import vn.garage.identity.infrastructure.SecurityConfiguration;
import vn.garage.identity.infrastructure.SessionValidityService;
import vn.garage.repair.application.StaffBookingQuery;
import vn.garage.repair.application.StaffBookingCommands;
import vn.garage.repair.application.VehicleIntakeService;
import vn.garage.repair.domain.BookingStore;
import vn.garage.repair.domain.RepairStatus;
import vn.garage.support.idempotency.IdempotencyExecutor;

@WebMvcTest(StaffBookingsController.class)
@Import({SecurityConfiguration.class, RepairErrors.class, StaffBookingsApiTest.ClockConfig.class})
class StaffBookingsApiTest {
    @Autowired MockMvc mvc;
    @MockitoBean StaffBookingQuery query;
    @MockitoBean VehicleIntakeService intake;
    @MockitoBean StaffBookingCommands commands;
    @MockitoBean SessionValidityService validity;

    @org.junit.jupiter.api.BeforeEach void validSession() { when(validity.valid(any())).thenReturn(true); }

    @Test
    void listIsStaffOnlyLocalDateAwareAndNeverCached() throws Exception {
        when(query.list(LocalDate.of(2031, 1, 6), "CONFIRMED", 0, 20))
                .thenReturn(new BookingStore.BookingPage(List.of(), 0, 20, 0, 0));
        mvc.perform(get("/api/staff/bookings").with(user(staff()))
                        .param("date", "2031-01-06").param("status", "CONFIRMED").with(csrf()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.items").isEmpty());
        verify(query).list(LocalDate.of(2031, 1, 6), "CONFIRMED", 0, 20);
        mvc.perform(get("/api/staff/bookings")).andExpect(status().isUnauthorized());
    }

    @Test
    void checkInUsesPrincipalActorAndRequiresCsrf() throws Exception {
        var result = new VehicleIntakeService.CheckInResult("7", "BK-7", BookingStore.BookingStatus.CHECKED_IN,
                3, "12", RepairStatus.IN_PROGRESS, 0, OffsetDateTime.parse("2031-01-06T01:00:00Z"));
        when(intake.checkIn(7, 2, 12345, "Tình trạng", null, 41)).thenReturn(result);
        mvc.perform(post("/api/staff/bookings/7/check-in").with(user(staff()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":2,\"odometerKm\":12345,\"conditionNotes\":\"Tình trạng\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/staff/bookings/7/check-in").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":2,\"odometerKm\":12345,\"conditionNotes\":\"Tình trạng\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.repairOrderId").value("12"))
                .andExpect(jsonPath("$.repairStatus").value("IN_PROGRESS"));
        verify(intake).checkIn(7, 2, 12345, "Tình trạng", null, 41);
    }

    @Test
    void rejectsInvalidIntakeBeforeCallingUseCase() throws Exception {
        mvc.perform(post("/api/staff/bookings/7/check-in").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":-1,\"odometerKm\":-1}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(intake);
    }

    @Test void cancelUsesActorKeyRequiresCsrfAndReturnsNoStore() throws Exception {
        var result = new StaffBookingCommands.BookingManagementResult("7", "BK-7",
                BookingStore.BookingStatus.CANCELLED, 4, "11",
                "2031-01-06T08:00:00+07:00",
                "2031-01-06T09:00:00+07:00");
        when(commands.cancel(7, 3, "Xe bận", "cancel-key", 41))
                .thenReturn(new IdempotencyExecutor.Result<>(200, result, false));
        String body = "{\"expectedVersion\":3,\"reason\":\"Xe bận\"}";
        mvc.perform(post("/api/staff/bookings/7/cancel").with(user(staff()))
                        .header("Idempotency-Key", "cancel-key").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/staff/bookings/7/cancel").with(user(staff())).with(csrf())
                        .header("Idempotency-Key", "cancel-key").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.bookingVersion").value(4));
        verify(commands).cancel(7, 3, "Xe bận", "cancel-key", 41);
    }

    @Test void requiresIdempotencyKeyAndValidCancelReason() throws Exception {
        mvc.perform(post("/api/staff/bookings/7/cancel").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":3,\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/staff/bookings/7/cancel").with(user(staff())).with(csrf())
                        .header("Idempotency-Key", "bad-reason").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":3,\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commands);
    }

    @Test void rejectsFractionalVersionBeforeCallingCommands() throws Exception {
        for (String action : List.of("cancel", "reschedule", "no-show")) {
            mvc.perform(post("/api/staff/bookings/7/" + action).with(user(staff())).with(csrf())
                            .header("Idempotency-Key", "bad-version").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"expectedVersion\":-0.5,\"reason\":\"Xe bận\",\"targetSlotId\":\"22\"}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(commands);
    }

    @Test void letsTheCommandValidateReasonLengthAfterNormalization() throws Exception {
        String reason = " " + "a".repeat(500) + " ";
        var result = new StaffBookingCommands.BookingManagementResult("7", "BK-7",
                BookingStore.BookingStatus.CANCELLED, 4, "11", "2031-01-06T01:00:00Z", "2031-01-06T02:00:00Z");
        when(commands.cancel(7, 3, reason, "trim-key", 41))
                .thenReturn(new IdempotencyExecutor.Result<>(200, result, false));
        mvc.perform(post("/api/staff/bookings/7/cancel").with(user(staff())).with(csrf())
                        .header("Idempotency-Key", "trim-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":3,\"reason\":\"" + reason + "\"}"))
                .andExpect(status().isOk());
        verify(commands).cancel(7, 3, reason, "trim-key", 41);
    }

    @Test void rescheduleAndNoShowRequireCsrfAndUseTheAuthenticatedActor() throws Exception {
        var moved = new StaffBookingCommands.BookingManagementResult("7", "BK-7",
                BookingStore.BookingStatus.CONFIRMED, 4, "22",
                "2031-01-07T10:00:00+07:00",
                "2031-01-07T11:00:00+07:00");
        var noShow = new StaffBookingCommands.BookingManagementResult("8", "BK-8",
                BookingStore.BookingStatus.NO_SHOW, 2, "12",
                "2031-01-06T08:00:00+07:00",
                "2031-01-06T09:00:00+07:00");
        when(commands.reschedule(7, 22, 3, "Khách đổi giờ", "move-key", 41))
                .thenReturn(new IdempotencyExecutor.Result<>(200, moved, false));
        when(commands.noShow(8, 1, "no-show-key", 41))
                .thenReturn(new IdempotencyExecutor.Result<>(200, noShow, false));

        mvc.perform(post("/api/staff/bookings/7/reschedule").with(user(staff()))
                        .header("Idempotency-Key", "move-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":3,\"targetSlotId\":\"22\",\"reason\":\"Khách đổi giờ\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/staff/bookings/7/reschedule").with(user(staff())).with(csrf())
                        .header("Idempotency-Key", "move-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":3,\"targetSlotId\":\"22\",\"reason\":\"Khách đổi giờ\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.slotId").value("22"))
                .andExpect(jsonPath("$.bookingVersion").value(4));
        mvc.perform(post("/api/staff/bookings/8/no-show").with(user(staff())).with(csrf())
                        .header("Idempotency-Key", "no-show-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookingStatus").value("NO_SHOW"));
        verify(commands).reschedule(7, 22, 3, "Khách đổi giờ", "move-key", 41);
        verify(commands).noShow(8, 1, "no-show-key", 41);
    }

    @Test void mapsFeatureStateAndInvariantErrorsWithoutIdentityCodes() throws Exception {
        when(intake.checkIn(7, 2, null, null, null, 41))
                .thenThrow(new VehicleIntakeService.BookingStateConflict());
        mvc.perform(post("/api/staff/bookings/7/check-in").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOOKING_STATE_CONFLICT"));
        when(intake.checkIn(8, 2, null, null, null, 41))
                .thenThrow(new VehicleIntakeService.RepairInvariantViolation());
        mvc.perform(post("/api/staff/bookings/8/check-in").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2}"))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("REPAIR_DATA_INCONSISTENT"));
    }

    @Test void walkInRequiresKeyAndUsesCanonicalInputAndSessionActor() throws Exception {
        var result = new VehicleIntakeService.CheckInResult("9", "BK-23456789ABCD",
                BookingStore.BookingStatus.CHECKED_IN, 0, "15", RepairStatus.IN_PROGRESS, 0,
                OffsetDateTime.parse("2031-01-06T01:00:00Z"));
        when(intake.walkIn(any(), eq("walk-key"), eq(41L)))
                .thenReturn(new IdempotencyExecutor.Result<>(201, result, false));
        String body = """
                {"contact":{"fullName":"Nguyễn Văn An","phone":"0912345678"},
                 "vehicle":{"type":"CAR","plateNumber":"51a-123.45"},
                 "serviceIds":["8","7"],"odometerKm":1000}
                """;
        mvc.perform(post("/api/staff/walk-ins").with(user(staff())).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        mvc.perform(post("/api/staff/walk-ins").with(user(staff())).with(csrf()).header("Idempotency-Key", "walk-key")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.bookingId").value("9")).andExpect(jsonPath("$.repairOrderId").value("15"));
        var command = org.mockito.ArgumentCaptor.forClass(VehicleIntakeService.WalkInCommand.class);
        verify(intake).walkIn(command.capture(), eq("walk-key"), eq(41L));
        org.junit.jupiter.api.Assertions.assertEquals("+84912345678", command.getValue().contact().phoneE164());
        org.junit.jupiter.api.Assertions.assertEquals(List.of(7L, 8L), command.getValue().serviceIds());
    }

    @Test void walkInRejectsMissingContactVehicleAndServiceData() throws Exception {
        mvc.perform(post("/api/staff/walk-ins").with(user(staff())).with(csrf()).header("Idempotency-Key", "x")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(intake);
    }

    private static GaragePrincipal staff() { return new GaragePrincipal(41, "staff", "Nhân viên", "STAFF", 0, "hash"); }

    @TestConfiguration static class ClockConfig {
        @Bean Clock testClock() { return Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC); }
    }
}
