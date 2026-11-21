package vn.garage.repair.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import vn.garage.repair.domain.BookingSlotRepository;
import vn.garage.repair.domain.BookingStore;
import vn.garage.support.audit.AuditWriter;
import vn.garage.support.idempotency.IdempotencyExecutor;

class StaffBookingCommandsTest {
    private BookingStore bookings;
    private BookingSlotRepository slots;
    private IdempotencyExecutor idempotency;
    private AuditWriter audit;
    private Clock clock;
    private StaffBookingCommands commands;

    @BeforeEach void setUp() {
        bookings = mock(BookingStore.class);
        slots = mock(BookingSlotRepository.class);
        idempotency = mock(IdempotencyExecutor.class);
        audit = mock(AuditWriter.class);
        clock = Clock.fixed(Instant.parse("2031-01-06T01:00:00Z"), ZoneOffset.UTC);
        commands = new StaffBookingCommands(bookings, slots, idempotency, audit, clock);
        when(idempotency.execute(anyString(), anyLong(), anyString(), any(), eq(StaffBookingCommands.BookingManagementResult.class), any()))
                .thenAnswer(invocation -> {
                    Supplier<IdempotencyExecutor.CommandResult<StaffBookingCommands.BookingManagementResult>> work = invocation.getArgument(5);
                    var result = work.get();
                    return new IdempotencyExecutor.Result<>(result.httpStatus(), result.body(), false);
                });
    }

    @Test void rescheduleLocksSlotsInIdOrderThenBookingAndWritesSnapshotAudit() {
        prepareBooking(22);
        when(slots.lockForBooking(11)).thenReturn(slot(11, "2031-01-07T10:00:00+07:00", "2031-01-07T11:00:00+07:00", 1, 0));
        when(slots.plateAlreadyBooked(11, "51A12345")).thenReturn(false);
        when(bookings.updateManagement(7, BookingStore.BookingStatus.CONFIRMED, 3, 11L,
                BookingStore.BookingStatus.CONFIRMED, "Khách đổi giờ", OffsetDateTime.parse("2031-01-06T01:00:00Z")))
                .thenReturn(true);

        var result = commands.reschedule(7, 11, 3, "  Khách đổi giờ  ", "move-key", 41);

        assertEquals("11", result.body().slotId());
        assertEquals(BookingStore.BookingStatus.CONFIRMED, result.body().bookingStatus());
        assertEquals(4, result.body().bookingVersion());
        InOrder locks = inOrder(bookings, slots);
        locks.verify(bookings).readCheckInHint(7);
        locks.verify(slots).lockForBooking(11);
        locks.verify(slots).lockForBooking(22);
        locks.verify(bookings).lockForManagement(7);
        verify(audit).write(eq(41L), eq("BOOKING_RESCHEDULED"), eq("BOOKING"), eq(7L), eq("Khách đổi giờ"), any(), any());
    }

    @Test void fullTargetKeepsBookingAndDoesNotWriteAudit() {
        prepareBooking();
        when(slots.lockForBooking(22)).thenReturn(slot(22, "2031-01-07T10:00:00+07:00", "2031-01-07T11:00:00+07:00", 1, 1));
        when(slots.plateAlreadyBooked(22, "51A12345")).thenReturn(false);

        assertThrows(StaffBookingCommands.SlotFull.class,
                () -> commands.reschedule(7, 22, 3, null, "full-key", 41));

        verify(bookings, never()).updateManagement(anyLong(), any(), anyLong(), any(), any(), any(), any());
        verifyNoInteractions(audit);
    }

    @Test void staleVersionTakesPrecedenceWhenAnotherStaffAlreadyMovedToTheTarget() {
        prepareBooking();
        assertThrows(StaffBookingCommands.StaleBookingVersion.class,
                () -> commands.reschedule(7, 11, 2, null, "stale-key", 41));
        verify(slots, times(1)).lockForBooking(11);
        verifyNoInteractions(audit);
        assertEquals("SAME_SLOT", assertThrows(StaffBookingCommands.BookingStateConflict.class,
                () -> commands.reschedule(7, 11, 3, null, "same-slot-key", 41)).code());
    }

    @Test void duplicateSlotPlateConstraintBecomesConflictWithoutAudit() {
        prepareBooking();
        when(slots.lockForBooking(22)).thenReturn(slot(22, "2031-01-07T10:00:00+07:00", "2031-01-07T11:00:00+07:00", 1, 0));
        when(slots.plateAlreadyBooked(22, "51A12345")).thenReturn(false);
        when(bookings.updateManagement(7, BookingStore.BookingStatus.CONFIRMED, 3, 22L,
                BookingStore.BookingStatus.CONFIRMED, null, OffsetDateTime.parse("2031-01-06T01:00:00Z")))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("UX_bookings_slot_plate_occupied"));

        assertThrows(StaffBookingCommands.BookingConflict.class,
                () -> commands.reschedule(7, 22, 3, null, "conflict-key", 41));
        verifyNoInteractions(audit);
    }

    @Test void cancelTrimsReasonAndNoShowRequiresTheSlotToHaveEnded() {
        prepareBooking();
        when(bookings.updateManagement(7, BookingStore.BookingStatus.CONFIRMED, 3, 11L,
                BookingStore.BookingStatus.CANCELLED, "Xe bận", OffsetDateTime.parse("2031-01-06T01:00:00Z")))
                .thenReturn(true);
        var cancelled = commands.cancel(7, 3, " Xe bận ", "cancel-key", 41);
        assertEquals(BookingStore.BookingStatus.CANCELLED, cancelled.body().bookingStatus());
        verify(audit).write(eq(41L), eq("BOOKING_CANCELLED"), eq("BOOKING"), eq(7L), eq("Xe bận"), any(), any());

        prepareBooking();
        when(slots.lockForBooking(11)).thenReturn(slot(11, "2031-01-06T08:00:00+07:00", "2031-01-06T09:00:00+07:00", 1, 1));
        assertThrows(StaffBookingCommands.NoShowTooEarly.class, () -> commands.noShow(7, 3, "early-key", 41));
        verify(bookings, never()).updateManagement(anyLong(), any(), anyLong(), any(), eq(BookingStore.BookingStatus.NO_SHOW), any(), any());
    }

    @Test void noShowAfterSlotEndWritesFixedReasonAndAudit() {
        prepareBooking();
        clock = Clock.fixed(Instant.parse("2031-01-06T02:00:01Z"), ZoneOffset.UTC);
        commands = new StaffBookingCommands(bookings, slots, idempotency, audit, clock);
        when(bookings.updateManagement(7, BookingStore.BookingStatus.CONFIRMED, 3, 11L,
                BookingStore.BookingStatus.NO_SHOW, "Khách không đến", OffsetDateTime.parse("2031-01-06T02:00:01Z")))
                .thenReturn(true);

        var result = commands.noShow(7, 3, "no-show-key", 41);

        assertEquals(BookingStore.BookingStatus.NO_SHOW, result.body().bookingStatus());
        verify(audit).write(eq(41L), eq("BOOKING_NO_SHOW"), eq("BOOKING"), eq(7L),
                eq("Khách không đến"), any(), any());
    }

    private void prepareBooking() {
        prepareBooking(11);
    }

    private void prepareBooking(long slotId) {
        when(bookings.readCheckInHint(7)).thenReturn(Optional.of(new BookingStore.BookingRef(7, slotId)));
        when(slots.lockForBooking(slotId)).thenReturn(slot(slotId, "2031-01-06T08:00:00+07:00", "2031-01-06T09:00:00+07:00", 1, 1));
        when(bookings.lockForManagement(7)).thenReturn(Optional.of(new BookingStore.ManagedBooking(7, "BK-7", "ONLINE",
                BookingStore.BookingStatus.CONFIRMED, slotId, 3, "CAR", "51A12345", "Nguyễn An", "51A-123.45")));
    }

    private static BookingSlotRepository.LockedSlot slot(long id, String startsAt, String endsAt, int capacity, int used) {
        return new BookingSlotRepository.LockedSlot(id, "CAR", OffsetDateTime.parse(startsAt),
                OffsetDateTime.parse(endsAt), capacity, used, false, 60, 14);
    }
}
