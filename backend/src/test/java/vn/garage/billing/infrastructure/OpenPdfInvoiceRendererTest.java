package vn.garage.billing.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import vn.garage.billing.application.InvoiceLineReader;
import vn.garage.billing.application.InvoiceOrderContextReader;
import vn.garage.billing.application.InvoicePdfRenderer;

import static org.junit.jupiter.api.Assertions.*;

class OpenPdfInvoiceRendererTest {
    private static final OffsetDateTime ISSUED_AT = OffsetDateTime.parse("2026-11-19T08:15:00Z");
    private static final OffsetDateTime PAID_AT = OffsetDateTime.parse("2026-11-19T09:30:00Z");
    private final OpenPdfInvoiceRenderer renderer = new OpenPdfInvoiceRenderer("Asia/Ho_Chi_Minh");

    @Test void liberationSansSupportsFullVietnameseDiacritics() throws Exception {
        BaseFont regular = BaseFont.createFont("liberation/LiberationSans-Regular.ttf",
                BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        BaseFont bold = BaseFont.createFont("liberation/LiberationSans-Bold.ttf",
                BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        String sample = "ĂÂĐÊÔƠƯăâđêôơưÁÀẢÃẠẮẰẲẴẶẤẦẨẪẬÉÈẺẼẸẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌỐỒỔỖỘỚỜỞỠỢÚÙỦŨỤỨỪỬỮỰÝỲỶỸỴ"
                + "áàảãạắằẳẵặấầẩẫậéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ";
        for (int i = 0; i < sample.length(); i++) {
            char ch = sample.charAt(i);
            assertTrue(regular.charExists(ch), "Regular font missing glyph: " + ch);
            assertTrue(bold.charExists(ch), "Bold font missing glyph: " + ch);
        }
    }

    @Test void rendersValidVietnamesePaidInvoicePdfWithAllDetails() throws Exception {
        var order = new InvoiceOrderContextReader.OrderContext(
                "BK-23456789ABCD", "Nguyễn Văn Ánh", "+84912345678",
                "CAR", "30A-123.45", "Toyota", "Vios", 45200,
                ISSUED_AT.minusHours(2), ISSUED_AT);
        var items = List.of(
                new InvoiceLineReader.Line("1", "LABOR", "Bảo dưỡng hệ thống phanh trước/sau", "Công", "1.000", 250_000, 250_000),
                new InvoiceLineReader.Line("2", "PART", "Dầu nhớt động cơ tổng hợp 5W-30", "Lít", "3.500", 120_000, 420_000)
        );
        var data = new InvoicePdfRenderer.DocumentData(
                "Garage Workshop", "0365000343", "INV-123456789ABC", "19",
                ISSUED_AT, 670_000, 670_000, "BANK_TRANSFER", "Trần Thu Ngân", PAID_AT, order, items);

        byte[] pdf = renderer.render(data);
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));

        try (var reader = new PdfReader(pdf)) {
            assertEquals(1, reader.getNumberOfPages());
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("GARAGE WORKSHOP"));
            assertTrue(text.contains("HÓA ĐƠN THANH TOÁN"));
            assertTrue(text.contains("INV-123456789ABC"));
            assertTrue(text.contains("ĐÃ THANH TOÁN"));
            assertTrue(text.contains("Nguyễn Văn Ánh"));
            assertTrue(text.contains("30A-123.45"));
            assertTrue(text.contains("Toyota Vios"));
            assertTrue(text.contains("Bảo dưỡng hệ thống phanh trước/sau"));
            assertTrue(text.contains("Dầu nhớt động cơ tổng hợp 5W-30"));
            assertTrue(text.contains("3.5"));
            assertTrue(text.contains("670.000 VND"));
            assertTrue(text.contains("Chuyển khoản"));
            assertTrue(text.contains("Trần Thu Ngân"));
            // 08:15 UTC -> 15:15 Asia/Ho_Chi_Minh; 09:30 UTC -> 16:30 Asia/Ho_Chi_Minh
            assertTrue(text.contains("19/11/2026 15:15"));
            assertTrue(text.contains("19/11/2026 16:30"));
        }
    }

    @Test void rendersZeroAmountNoChargeInvoiceWithEmptyItemsAndMultiPageInvoices() throws Exception {
        var order = new InvoiceOrderContextReader.OrderContext(
                "BK-ZERO00000001", "Lê Minh Đức", "+84987654321",
                "MOTORBIKE", "29B1-999.99", null, null, null,
                ISSUED_AT.minusHours(1), ISSUED_AT);
        var zero = new InvoicePdfRenderer.DocumentData(
                "Garage Workshop", "0365000343", "INV-ZERO00000001", "20",
                ISSUED_AT, 0, 0, "NO_CHARGE", "Admin", PAID_AT, order, List.of());

        byte[] zeroPdf = renderer.render(zero);
        try (var reader = new PdfReader(zeroPdf)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("Hóa đơn không phát sinh hạng mục."));
            assertTrue(text.contains("Miễn phí"));
            assertTrue(text.contains("0 VND"));
            assertTrue(text.contains("Xe máy"));
        }

        List<InvoiceLineReader.Line> many = new ArrayList<>();
        for (int i = 1; i <= 35; i++) {
            many.add(new InvoiceLineReader.Line(Integer.toString(i), "LABOR",
                    "Hạng mục kiểm tra định kỳ số " + i, "Công", "1.000", 10_000, 10_000));
        }
        var longInvoice = new InvoicePdfRenderer.DocumentData(
                "Garage Workshop", "0365000343", "INV-LONG00000001", "21",
                ISSUED_AT, 350_000, 350_000, "CASH", "Nhân viên", PAID_AT, order, many);
        byte[] longPdf = renderer.render(longInvoice);
        try (var reader = new PdfReader(longPdf)) {
            assertTrue(reader.getNumberOfPages() >= 2);
            String lastPage = new PdfTextExtractor(reader).getTextFromPage(reader.getNumberOfPages());
            assertTrue(lastPage.contains("350.000 VND"));
            assertTrue(lastPage.contains("Tiền mặt"));
        }
    }
}
