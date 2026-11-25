package vn.garage.repair.domain;

import java.time.OffsetDateTime;

public final class BookingSlotPolicy {
    private BookingSlotPolicy() { }

    public static void validate(boolean closed, String slotVehicleType, String requestedType,
            int capacity, int used, OffsetDateTime startsAt, OffsetDateTime now,
            int minimumLeadMinutes, int maximumAdvanceDays) {
        validateWindow(closed, slotVehicleType, requestedType, startsAt, now,
                minimumLeadMinutes, maximumAdvanceDays);
        validateCapacity(capacity, used);
    }

    public static void validateWindow(boolean closed, String slotVehicleType, String requestedType,
            OffsetDateTime startsAt, OffsetDateTime now, int minimumLeadMinutes, int maximumAdvanceDays) {
        if (!requestedType.equals(slotVehicleType)) throw new IllegalArgumentException("SLOT_UNAVAILABLE");
        if (closed || startsAt.isBefore(now.plusMinutes(minimumLeadMinutes))) {
            throw new IllegalArgumentException("SLOT_UNAVAILABLE");
        }
        if (startsAt.withOffsetSameInstant(now.getOffset()).toLocalDate()
                .isAfter(now.toLocalDate().plusDays(maximumAdvanceDays))) {
            throw new IllegalArgumentException("SLOT_UNAVAILABLE");
        }
    }

    public static void validateCapacity(int capacity, int used) {
        if (used >= capacity) throw new IllegalArgumentException("SLOT_FULL");
    }
}
