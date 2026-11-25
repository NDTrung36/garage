package vn.garage.reporting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import vn.garage.reporting.application.AdminReportQuery;

@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportsController {
    private final AdminReportQuery reports;

    public AdminReportsController(AdminReportQuery reports) { this.reports = reports; }

    @GetMapping
    public ResponseEntity<AdminReportQuery.Report> report(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through,
            @RequestParam(defaultValue = "5") BigDecimal lowStockThreshold) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(reports.load(from, through, lowStockThreshold));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalidFilter() {
        return ResponseEntity.badRequest().body(java.util.Map.of("code", "INVALID_REPORT_FILTER",
                "message", "Khoảng ngày hoặc ngưỡng tồn kho không hợp lệ."));
    }
}
