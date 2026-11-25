package vn.garage.repair.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import vn.garage.catalog.application.BookingServiceCatalog;
import vn.garage.customer.application.CustomerVehicleOnboarding;
import vn.garage.customer.domain.ContactAndVehicle;
import vn.garage.repair.domain.BookingSlotPolicy;
import vn.garage.repair.domain.BookingSlotRepository;
import vn.garage.repair.domain.BookingNotificationStore;
import vn.garage.repair.domain.GuestBookingRequest;
import vn.garage.repair.infrastructure.JdbcBookingNotificationStore;
import vn.garage.support.idempotency.IdempotencyExecutor;

@Service
public class GuestBookingService {
    private static final String SCOPE = "public.booking.create";
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final long JS_SAFE_INTEGER = 9_007_199_254_740_991L;
    private static final ZoneId GARAGE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate db;
    private final IdempotencyExecutor idempotency;
    private final BookingSlotRepository slots;
    private final BookingServiceCatalog services;
    private final CustomerVehicleOnboarding customers;
    private final ObjectMapper json;
    private final Clock clock;
    private final BookingNotificationStore notifications;

    @Autowired
    public GuestBookingService(JdbcTemplate db, IdempotencyExecutor idempotency, BookingSlotRepository slots,
            BookingServiceCatalog services, CustomerVehicleOnboarding customers, ObjectMapper json,
            Clock clock, BookingNotificationStore notifications) {
        this.db = db; this.idempotency = idempotency; this.slots = slots;
        this.services = services; this.customers = customers; this.json = json; this.clock = clock;
        this.notifications = notifications;
    }

    public GuestBookingService(JdbcTemplate db, IdempotencyExecutor idempotency, BookingSlotRepository slots,
            BookingServiceCatalog services, CustomerVehicleOnboarding customers, ObjectMapper json,
            Clock clock) {
        this(db, idempotency, slots, services, customers, json, clock, new JdbcBookingNotificationStore(db));
    }

    public GuestBookingService(JdbcTemplate db, IdempotencyExecutor idempotency, BookingSlotRepository slots,
            BookingServiceCatalog services, CustomerVehicleOnboarding customers, Clock clock) {
        this(db, idempotency, slots, services, customers, new ObjectMapper(), clock);
    }

    private static final int BOOKING_CODE_ATTEMPTS = 3;

    public BookingResult create(GuestBookingRequest request, String requestKey) {
        Object fingerprint = request.notificationChannel() == null
                ? LegacyBookingPayload.from(request)
                : new SelectedChannelPayload(LegacyBookingPayload.from(request), request.notificationChannel());
        String hash = IdempotencyExecutor.hash(json, fingerprint);
        for (int attempt = 1; ; attempt++) {
            try {
                return idempotency.executeWithHash(SCOPE, requestKey, hash, BookingResult.class,
                        () -> new IdempotencyExecutor.Response<>(201, createBooking(request))).body();
            } catch (BookingCodeCollisionException collision) {
                if (attempt >= BOOKING_CODE_ATTEMPTS) throw collision;
            } catch (IdempotencyExecutor.ConflictException conflict) {
                throw new IdempotencyConflictException(conflict);
            } catch (vn.garage.support.transaction.SqlServerWriteTransactions.LockTimeoutException
                     | vn.garage.support.transaction.SqlServerWriteTransactions.DeadlockRetriesExhaustedException timeout) {
                throw new RequestInProgressException(timeout);
            }
        }
    }

    private BookingResult createBooking(GuestBookingRequest request) {
            var slot = slots.lockForBooking(request.slotId());
            OffsetDateTime now = OffsetDateTime.now(clock.withZone(GARAGE_ZONE));
            BookingSlotPolicy.validateWindow(slot.closed(), slot.vehicleType(), request.vehicleType(),
                    slot.startsAt(), now, slot.minimumLeadMinutes(), slot.maximumAdvanceDays());
            if (slots.plateAlreadyBooked(slot.id(), request.plateNormalized())) {
                throw new BookingConflictException();
            }
            if (slot.used() >= slot.capacity()) throw new SlotFullException();

            List<BookingServiceCatalog.ServiceSnapshot> selected = services.activeForBooking(
                    request.serviceIds(), request.vehicleType());
            long total = selected.stream().mapToLong(BookingServiceCatalog.ServiceSnapshot::referencePrice)
                    .reduce(0L, Math::addExact);
            if (total > JS_SAFE_INTEGER) throw new IllegalArgumentException("BOOKING_TOTAL_TOO_LARGE");

            ContactAndVehicle snapshot = ContactAndVehicle.from(request.fullName(), request.phoneE164(),
                    request.vehicleType(), request.plateDisplay(), request.brand(), request.model());
            var customerVehicle = customers.obtain(snapshot);
            snapshot = customerVehicle.snapshot();
            String code = newBookingCode();
            Long bookingId;
            try {
                bookingId = db.queryForObject("""
                        INSERT dbo.bookings(code,customer_id,vehicle_id,slot_id,source,status,vehicle_type_snapshot,
                            contact_name_snapshot,contact_phone_snapshot,plate_snapshot,plate_normalized_snapshot,
                            brand_snapshot,model_snapshot,customer_note,created_by)
                        OUTPUT INSERTED.id VALUES(?,?,?,?,'ONLINE','CONFIRMED',?,?,?,?,?,?,?,?,NULL)
                        """, Long.class, code, customerVehicle.customerId(), customerVehicle.vehicleId(), slot.id(),
                        snapshot.vehicleType(), snapshot.fullName(), snapshot.phoneE164(), snapshot.plateDisplay(),
                        snapshot.plateNormalized(), snapshot.brand(), snapshot.model(), request.note());
            } catch (org.springframework.dao.DuplicateKeyException duplicate) {
                String details = duplicate.getMessage() == null ? "" : duplicate.getMessage();
                if (details.contains("UX_bookings_code")) throw new BookingCodeCollisionException(duplicate);
                if (details.contains("UX_bookings_slot_plate_occupied")) throw new BookingConflictException();
                throw duplicate;
            }
            for (var service : selected) {
                db.update("""
                        INSERT dbo.booking_services(booking_id,service_id,service_name_snapshot,reference_price_snapshot)
                        VALUES(?,?,?,?)
                        """, bookingId, service.id(), service.name(), service.referencePrice());
            }
            if (request.notificationChannel() != null) {
                OffsetDateTime expiresAt = now.plusMinutes(15);
                if (slot.startsAt().isBefore(expiresAt)) expiresAt = slot.startsAt();
                notifications.enqueue(bookingId, request.notificationChannel(), 0, slot.startsAt(), now, expiresAt);
            }
            var result = new BookingResult(code, "CONFIRMED", format(slot.startsAt()), format(slot.endsAt()),
                    request.vehicleType(), selected.stream().map(s -> new BookedService(s.name(), s.referencePrice())).toList(), total);
            return result;
    }

    private static String newBookingCode() {
        StringBuilder value = new StringBuilder("BK-");
        for (int i = 0; i < 12; i++) value.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return value.toString();
    }

    private static String format(OffsetDateTime value) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value);
    }

    public record BookedService(String name, long referencePrice) { }
    private record LegacyBookingPayload(String fullName, String phoneE164, String vehicleType,
            String plateDisplay, String plateNormalized, String brand, String model,
            List<Long> serviceIds, long slotId, String note) {
        static LegacyBookingPayload from(GuestBookingRequest request) {
            return new LegacyBookingPayload(request.fullName(), request.phoneE164(), request.vehicleType(),
                    request.plateDisplay(), request.plateNormalized(), request.brand(), request.model(),
                    request.serviceIds(), request.slotId(), request.note());
        }
    }
    private record SelectedChannelPayload(LegacyBookingPayload booking,
                                          vn.garage.repair.domain.BookingNotificationChannel notificationChannel) { }
    public record BookingResult(String bookingCode, String status, String startsAt, String endsAt,
                                String vehicleType, List<BookedService> services, long referenceTotal) { }
    public static class BookingConflictException extends RuntimeException { }
    public static class SlotFullException extends RuntimeException { }
    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(Throwable cause) { super(cause); }
    }
    public static class RequestInProgressException extends RuntimeException {
        public RequestInProgressException(Throwable cause) { super(cause); }
    }
    public static class BookingCodeCollisionException extends RuntimeException {
        public BookingCodeCollisionException(Throwable cause) { super(cause); }
    }
}
