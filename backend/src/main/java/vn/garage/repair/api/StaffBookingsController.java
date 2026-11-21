package vn.garage.repair.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.garage.identity.infrastructure.GaragePrincipal;
import vn.garage.customer.domain.ContactAndVehicle;
import vn.garage.repair.application.StaffBookingQuery;
import vn.garage.repair.application.StaffBookingCommands;
import vn.garage.repair.application.VehicleIntakeService;
import vn.garage.support.idempotency.IdempotencyExecutor;

@RestController
public class StaffBookingsController {
    private final StaffBookingQuery query;
    private final VehicleIntakeService intake;
    private final StaffBookingCommands commands;

    public StaffBookingsController(StaffBookingQuery query, VehicleIntakeService intake, StaffBookingCommands commands) {
        this.query = query; this.intake = intake; this.commands = commands;
    }

    @GetMapping("/api/staff/bookings")
    public ResponseEntity<?> list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(query.list(date, status, page == null ? 0 : page, size == null ? 20 : size));
    }

    @PostMapping("/api/staff/bookings/{id}/reschedule")
    public ResponseEntity<StaffBookingCommands.BookingManagementResult> reschedule(@PathVariable String id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody RescheduleRequest request,
            Authentication authentication) {
        GaragePrincipal actor = (GaragePrincipal) authentication.getPrincipal();
        var result = commands.reschedule(parseId(id), parseId(request.targetSlotId()), parseVersion(request.expectedVersion()),
                request.reason(), key, actor.id());
        return ResponseEntity.status(result.httpStatus()).cacheControl(CacheControl.noStore()).body(result.body());
    }

    @PostMapping("/api/staff/bookings/{id}/cancel")
    public ResponseEntity<StaffBookingCommands.BookingManagementResult> cancel(@PathVariable String id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody CancelRequest request,
            Authentication authentication) {
        GaragePrincipal actor = (GaragePrincipal) authentication.getPrincipal();
        var result = commands.cancel(parseId(id), parseVersion(request.expectedVersion()), request.reason(), key, actor.id());
        return ResponseEntity.status(result.httpStatus()).cacheControl(CacheControl.noStore()).body(result.body());
    }

    @PostMapping("/api/staff/bookings/{id}/no-show")
    public ResponseEntity<StaffBookingCommands.BookingManagementResult> noShow(@PathVariable String id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody NoShowRequest request,
            Authentication authentication) {
        GaragePrincipal actor = (GaragePrincipal) authentication.getPrincipal();
        var result = commands.noShow(parseId(id), parseVersion(request.expectedVersion()), key, actor.id());
        return ResponseEntity.status(result.httpStatus()).cacheControl(CacheControl.noStore()).body(result.body());
    }

    @PostMapping("/api/staff/bookings/{id}/check-in")
    public ResponseEntity<VehicleIntakeService.CheckInResult> checkIn(@PathVariable String id,
            @Valid @RequestBody CheckInRequest request, Authentication authentication) {
        long bookingId = parseId(id);
        GaragePrincipal actor = (GaragePrincipal) authentication.getPrincipal();
        var result = intake.checkIn(bookingId, request.expectedVersion(), request.odometerKm(),
                request.conditionNotes(), request.internalNotes(), actor.id());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @PostMapping("/api/staff/walk-ins")
    public ResponseEntity<VehicleIntakeService.CheckInResult> walkIn(
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody WalkInRequest request,
            Authentication authentication) {
        GaragePrincipal actor = (GaragePrincipal) authentication.getPrincipal();
        ContactAndVehicle contact = ContactAndVehicle.from(request.contact().fullName(), request.contact().phone(),
                request.vehicle().type(), request.vehicle().plateNumber(), request.vehicle().brand(), request.vehicle().model());
        List<Long> serviceIds = request.serviceIds().stream().map(StaffBookingsController::parseId).toList();
        var command = new VehicleIntakeService.WalkInCommand(contact, serviceIds, request.note(),
                request.odometerKm(), request.conditionNotes(), request.internalNotes());
        IdempotencyExecutor.Result<VehicleIntakeService.CheckInResult> result = intake.walkIn(command, key, actor.id());
        return ResponseEntity.status(result.httpStatus()).cacheControl(CacheControl.noStore()).body(result.body());
    }

    private static long parseId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw new InvalidBookingId();
        try { return Long.parseLong(value); }
        catch (NumberFormatException invalid) { throw new InvalidBookingId(); }
    }

    public record CheckInRequest(@jakarta.validation.constraints.NotNull @Min(0) Long expectedVersion,
                                 @Min(0) Integer odometerKm,
                                 @Size(max = 2000) String conditionNotes,
                                 @Size(max = 2000) String internalNotes) { }

    private static long parseVersion(JsonNode version) {
        if (version == null || !version.isIntegralNumber() || !version.canConvertToLong() || version.longValue() < 0) {
            throw new IllegalArgumentException("INVALID_INPUT");
        }
        return version.longValue();
    }

    public record RescheduleRequest(JsonNode expectedVersion,
                                    @NotBlank @Size(max = 19) String targetSlotId,
                                    String reason) { }
    public record CancelRequest(JsonNode expectedVersion, @NotBlank String reason) { }
    public record NoShowRequest(JsonNode expectedVersion) { }

    public record ContactRequest(@NotBlank @Size(min = 2, max = 100) String fullName,
                                 @NotBlank @Size(max = 40) String phone) { }
    public record VehicleRequest(@NotBlank String type, @NotBlank @Size(max = 40) String plateNumber,
                                 @Size(max = 100) String brand, @Size(max = 100) String model) { }
    public record WalkInRequest(@NotNull @Valid ContactRequest contact,
                                @NotNull @Valid VehicleRequest vehicle,
                                @NotEmpty @Size(max = 50) List<@NotBlank String> serviceIds,
                                @Size(max = 1000) String note,
                                @Min(0) Integer odometerKm,
                                @Size(max = 2000) String conditionNotes,
                                @Size(max = 2000) String internalNotes) { }

    public static final class InvalidBookingId extends RuntimeException { }
}
