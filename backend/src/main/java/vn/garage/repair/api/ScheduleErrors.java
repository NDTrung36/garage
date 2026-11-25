package vn.garage.repair.api;

import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vn.garage.repair.application.SlotGenerator.ScheduleException;
import vn.garage.support.transaction.SqlServerWriteTransactions;

@RestControllerAdvice(assignableTypes = {PublicSlotsController.class, AdminScheduleController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ScheduleErrors {
    @ExceptionHandler(ScheduleException.class)
    public ResponseEntity<Map<String, String>> scheduleError(ScheduleException error) {
        var response = ResponseEntity.status(error.status());
        if (error.status() == 503) response.header("Retry-After", "60");
        String message = switch (error.getMessage()) {
            case "SLOT_SCHEDULE_UNAVAILABLE" -> "Lịch chưa sẵn sàng. Vui lòng thử lại sau.";
            case "STALE_VERSION" -> "Dữ liệu đã thay đổi. Vui lòng tải lại.";
            default -> "Không thể cập nhật lịch.";
        };
        return response.body(Map.of("code", error.getMessage(), "message", message));
    }

    @ExceptionHandler({SqlServerWriteTransactions.LockTimeoutException.class,
            SqlServerWriteTransactions.DeadlockRetriesExhaustedException.class})
    public ResponseEntity<Map<String, String>> busySchedule() {
        return ResponseEntity.status(503).header(HttpHeaders.RETRY_AFTER, "1")
                .body(Map.of("code", "REQUEST_IN_PROGRESS",
                        "message", "Hệ thống lịch đang được cập nhật. Vui lòng thử lại."));
    }
}
