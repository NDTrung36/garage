package vn.garage.repair.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import vn.garage.repair.domain.BookingSlotPolicy;
import vn.garage.repair.domain.BookingSlotRepository;
import vn.garage.repair.domain.BookingStore;
import vn.garage.support.audit.AuditWriter;
import vn.garage.support.idempotency.IdempotencyExecutor;

@Service
public class StaffBookingCommands {
    private static final ZoneId GARAGE_ZONE = ZoneId.of(SlotGenerator.TIME_ZONE);
    private static final String NO_SHOW_REASON = "Khách không đến";

    private final BookingStore bookings;
    private final BookingSlotRepository slots;
    private final IdempotencyExecutor idempotency;
    private final AuditWriter audit;
    private final Clock clock;

    public StaffBookingCommands(BookingStore bookings, BookingSlotRepository slots,
                                IdempotencyExecutor idempotency, AuditWriter audit, Clock clock) {
        this.bookings = bookings;
        this.slots = slots;
        this.idempotency = idempotency;
        this.audit = audit;
        this.clock = clock;
    }

    public IdempotencyExecutor.Result<BookingManagementResult> reschedule(long bookingId, long targetSlotId,
            long expectedVersion, String rawReason, String key, long actorId) {
        validateIds(bookingId, expectedVersion, actorId);
        if (targetSlotId <= 0) throw new IllegalArgumentException("INVALID_SLOT_ID");
        String reason = optionalReason(rawReason);
        var payload = new ReschedulePayload(bookingId, targetSlotId, expectedVersion, reason);
        return execute("repair.booking.reschedule", key, actorId, payload, () -> rescheduleInTransaction(payload, actorId));
    }

    public IdempotencyExecutor.Result<BookingManagementResult> cancel(long bookingId, long expectedVersion,
            String rawReason, String key, long actorId) {
        validateIds(bookingId, expectedVersion, actorId);
        String reason = requiredReason(rawReason);
        var payload = new CancelPayload(bookingId, expectedVersion, reason);
        return execute("repair.booking.cancel", key, actorId, payload, () -> cancelInTransaction(payload, actorId));
    }

    public IdempotencyExecutor.Result<BookingManagementResult> noShow(long bookingId, long expectedVersion,
            String key, long actorId) {
        validateIds(bookingId, expectedVersion, actorId);
        var payload = new NoShowPayload(bookingId, expectedVersion);
        return execute("repair.booking.no-show", key, actorId, payload, () -> noShowInTransaction(payload, actorId));
    }

    private IdempotencyExecutor.Result<BookingManagementResult> execute(String useCase, String key, long actorId,
            Object payload, java.util.function.Supplier<BookingManagementResult> command) {
        return idempotency.execute(useCase, actorId, key, payload, BookingManagementResult.class,
                () -> new IdempotencyExecutor.Success<>(200, command.get()));
    }

    private BookingManagementResult rescheduleInTransaction(ReschedulePayload request, long actorId) {
        BookingStore.BookingRef hint = bookings.readCheckInHint(request.bookingId())
                .orElseThrow(BookingNotFound::new);
        if (hint.slotId() == null) throw new BookingStateConflict();
        var lockedSlots = lockSlots(hint.slotId(), request.targetSlotId());
        var oldSlot = lockedSlots.get(hint.slotId());
        var target = lockedSlots.get(request.targetSlotId());

        BookingStore.ManagedBooking booking = lockConfirmed(request.bookingId(), hint.slotId(), request.expectedVersion());
        if (hint.slotId() == request.targetSlotId()) throw new BookingStateConflict("SAME_SLOT");
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(GARAGE_ZONE));
        try {
            BookingSlotPolicy.validateWindow(target.closed(), target.vehicleType(), booking.vehicleType(),
                    target.startsAt(), now, target.minimumLeadMinutes(), target.maximumAdvanceDays());
        } catch (IllegalArgumentException invalid) {
            throw new SlotUnavailable();
        }
        if (slots.plateAlreadyBooked(target.id(), booking.normalizedPlate())) throw new BookingConflict();
        try {
            BookingSlotPolicy.validateCapacity(target.capacity(), target.used());
        } catch (IllegalArgumentException full) {
            throw new SlotFull();
        }

        var before = snapshot(booking, oldSlot);
        if (!update(booking.id(), BookingStore.BookingStatus.CONFIRMED,
                request.expectedVersion(), target.id(), BookingStore.BookingStatus.CONFIRMED,
                request.reason(), now.withOffsetSameInstant(ZoneOffset.UTC))) throw new StaleBookingVersion();
        var result = result(booking, target, BookingStore.BookingStatus.CONFIRMED);
        audit.write(actorId, "BOOKING_RESCHEDULED", "BOOKING", booking.id(), request.reason(),
                before, snapshot(result));
        return result;
    }

    private BookingManagementResult cancelInTransaction(CancelPayload request, long actorId) {
        LockedCurrent current = lockCurrent(request.bookingId(), request.expectedVersion());
        var before = snapshot(current.booking(), current.slot());
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        if (!update(current.booking().id(), BookingStore.BookingStatus.CONFIRMED,
                request.expectedVersion(), current.booking().slotId(), BookingStore.BookingStatus.CANCELLED,
                request.reason(), now)) throw new StaleBookingVersion();
        var result = result(current.booking(), current.slot(), BookingStore.BookingStatus.CANCELLED);
        audit.write(actorId, "BOOKING_CANCELLED", "BOOKING", current.booking().id(), request.reason(),
                before, snapshot(result));
        return result;
    }

    private BookingManagementResult noShowInTransaction(NoShowPayload request, long actorId) {
        LockedCurrent current = lockCurrent(request.bookingId(), request.expectedVersion());
        OffsetDateTime nowGarage = OffsetDateTime.now(clock.withZone(GARAGE_ZONE));
        if (!nowGarage.isAfter(current.slot().endsAt())) throw new NoShowTooEarly();
        var before = snapshot(current.booking(), current.slot());
        if (!update(current.booking().id(), BookingStore.BookingStatus.CONFIRMED,
                request.expectedVersion(), current.booking().slotId(), BookingStore.BookingStatus.NO_SHOW,
                NO_SHOW_REASON, nowGarage.withOffsetSameInstant(ZoneOffset.UTC))) throw new StaleBookingVersion();
        var result = result(current.booking(), current.slot(), BookingStore.BookingStatus.NO_SHOW);
        audit.write(actorId, "BOOKING_NO_SHOW", "BOOKING", current.booking().id(), NO_SHOW_REASON,
                before, snapshot(result));
        return result;
    }

    private LockedCurrent lockCurrent(long bookingId, long expectedVersion) {
        BookingStore.BookingRef hint = bookings.readCheckInHint(bookingId).orElseThrow(BookingNotFound::new);
        if (hint.slotId() == null) throw new BookingStateConflict();
        BookingSlotRepository.LockedSlot slot = slots.lockForBooking(hint.slotId());
        BookingStore.ManagedBooking booking = lockConfirmed(bookingId, hint.slotId(), expectedVersion);
        return new LockedCurrent(booking, slot);
    }

    private BookingStore.ManagedBooking lockConfirmed(long bookingId, long hintedSlotId, long expectedVersion) {
        BookingStore.ManagedBooking booking = bookings.lockForManagement(bookingId).orElseThrow(BookingNotFound::new);
        if (!"ONLINE".equals(booking.source()) || booking.slotId() == null
                || booking.status() != BookingStore.BookingStatus.CONFIRMED) throw new BookingStateConflict();
        if (booking.slotId() != hintedSlotId || booking.version() != expectedVersion) throw new StaleBookingVersion();
        return booking;
    }

    private Map<Long, BookingSlotRepository.LockedSlot> lockSlots(long firstId, long secondId) {
        Map<Long, BookingSlotRepository.LockedSlot> result = new TreeMap<>();
        for (long id : new java.util.TreeSet<>(java.util.List.of(firstId, secondId))) {
            try {
                result.put(id, slots.lockForBooking(id));
            } catch (IllegalArgumentException missing) {
                throw new SlotUnavailable();
            }
        }
        return result;
    }

    private boolean update(long bookingId, BookingStore.BookingStatus expectedStatus, long expectedVersion,
                           Long slotId, BookingStore.BookingStatus status, String reason,
                           OffsetDateTime updatedAt) {
        try {
            return bookings.updateManagement(bookingId, expectedStatus, expectedVersion, slotId, status,
                    reason, updatedAt);
        } catch (DuplicateKeyException conflict) {
            throw new BookingConflict(conflict);
        }
    }

    private static Map<String, Object> snapshot(BookingStore.ManagedBooking booking,
                                                BookingSlotRepository.LockedSlot slot) {
        return Map.of("bookingId", booking.id(), "bookingCode", booking.code(), "status", booking.status(),
                "slotId", slot.id(), "startsAt", slot.startsAt(), "endsAt", slot.endsAt(),
                "version", booking.version());
    }

    private static Map<String, Object> snapshot(BookingManagementResult result) {
        return Map.of("bookingId", result.bookingId(), "bookingCode", result.bookingCode(),
                "status", result.bookingStatus(), "slotId", result.slotId(),
                "startsAt", result.startsAt(), "endsAt", result.endsAt(), "version", result.bookingVersion());
    }

    private static BookingManagementResult result(BookingStore.ManagedBooking booking,
            BookingSlotRepository.LockedSlot slot, BookingStore.BookingStatus status) {
        return new BookingManagementResult(Long.toString(booking.id()), booking.code(), status,
                booking.version() + 1, Long.toString(slot.id()),
                slot.startsAt().toInstant().toString(), slot.endsAt().toInstant().toString());
    }

    private static void validateIds(long bookingId, long expectedVersion, long actorId) {
        if (bookingId <= 0 || expectedVersion < 0 || actorId <= 0) throw new IllegalArgumentException("INVALID_INPUT");
    }

    private static String optionalReason(String raw) {
        if (raw == null) return null;
        String value = raw.strip();
        if (value.isEmpty()) return null;
        if (value.length() > 500) throw new IllegalArgumentException("INVALID_REASON");
        return value;
    }

    private static String requiredReason(String raw) {
        String value = optionalReason(raw);
        if (value == null) throw new IllegalArgumentException("INVALID_REASON");
        return value;
    }

    public record BookingManagementResult(String bookingId, String bookingCode,
            BookingStore.BookingStatus bookingStatus, long bookingVersion, String slotId,
            String startsAt, String endsAt) { }
    private record ReschedulePayload(long bookingId, long targetSlotId, long expectedVersion, String reason) { }
    private record CancelPayload(long bookingId, long expectedVersion, String reason) { }
    private record NoShowPayload(long bookingId, long expectedVersion) { }
    private record LockedCurrent(BookingStore.ManagedBooking booking, BookingSlotRepository.LockedSlot slot) { }

    public static class BookingNotFound extends RuntimeException { }
    public static class BookingStateConflict extends RuntimeException {
        private final String code;
        public BookingStateConflict() { this("BOOKING_STATE_CONFLICT"); }
        public BookingStateConflict(String code) { this.code = code; }
        public String code() { return code; }
    }
    public static class StaleBookingVersion extends RuntimeException { }
    public static class NoShowTooEarly extends RuntimeException { }
    public static class SlotUnavailable extends RuntimeException { }
    public static class SlotFull extends RuntimeException { }
    public static class BookingConflict extends RuntimeException {
        public BookingConflict() { super(); }
        public BookingConflict(Throwable cause) { super(cause); }
    }
}
