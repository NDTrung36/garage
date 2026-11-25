package vn.garage.inventory.domain;

import java.util.Optional;

public interface PartRepository {
    final class DuplicateCode extends RuntimeException { }
    final class StaleVersion extends RuntimeException { }
    final class UnitLocked extends RuntimeException { }

    record UpdatedPart(PartView before, PartView after) { }

    PartPage list(int page, int size, String query, Boolean active, String vehicleType);
    Optional<PartView> findById(long id);
    PartView create(Part part);
    Optional<PartView> update(long id, String name, String unit, String vehicleType,
                              Long referencePrice, Boolean active, long expectedVersion);
    default Optional<UpdatedPart> updateWithBefore(long id, String name, String unit, String vehicleType,
                                                   Long referencePrice, Boolean active, long expectedVersion) {
        Optional<PartView> before = findById(id);
        if (before.isEmpty()) return Optional.empty();
        return update(id, name, unit, vehicleType, referencePrice, active, expectedVersion)
                .map(after -> new UpdatedPart(before.get(), after));
    }
    boolean hasMovements(long partId);
}
