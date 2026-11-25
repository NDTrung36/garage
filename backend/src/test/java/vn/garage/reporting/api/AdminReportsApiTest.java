package vn.garage.reporting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.garage.reporting.application.AdminReportQuery;
import vn.garage.reporting.domain.AdminReportStore;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminReportsApiTest {
    @Test
    void acceptsDecimalLowStockThresholdUpToThreeDecimalsAndSetsNoStore() throws Exception {
        var reports = mock(AdminReportQuery.class);
        var from = LocalDate.of(2026, 11, 1);
        var through = LocalDate.of(2026, 11, 25);
        var threshold = new BigDecimal("1.5");
        when(reports.load(from, through, threshold)).thenReturn(new AdminReportQuery.Report(
                from, through, threshold, List.of(),
                new AdminReportQuery.Revenue(0, 0, 0, 0), List.of(), List.of()));

        var mvc = MockMvcBuilders.standaloneSetup(new AdminReportsController(reports)).build();
        mvc.perform(get("/api/admin/reports")
                        .param("from", "2026-11-01")
                        .param("through", "2026-11-25")
                        .param("lowStockThreshold", "1.5"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.lowStockThreshold").value(1.5));

        mvc.perform(get("/api/admin/reports")
                        .param("from", "2026-11-01")
                        .param("through", "2026-11-25")
                        .param("lowStockThreshold", "not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REPORT_FILTER"));
    }

    @Test
    void queryRejectsNegativeOrMoreThanThreeDecimalPlaces() {
        var query = new AdminReportQuery(mock(AdminReportStore.class));
        var from = LocalDate.of(2026, 11, 1);
        var through = LocalDate.of(2026, 11, 25);
        assertThrows(IllegalArgumentException.class, () -> query.load(from, through, new BigDecimal("-0.1")));
        assertThrows(IllegalArgumentException.class, () -> query.load(from, through, new BigDecimal("1.2345")));
        assertThrows(IllegalArgumentException.class, () -> query.load(from, through, new BigDecimal("1000000.001")));
    }
}
