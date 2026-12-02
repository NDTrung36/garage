package vn.garage.billing.infrastructure;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.garage.billing.application.InvoiceLineReader;
import vn.garage.billing.application.InvoicePdfRenderer;

@Component
public class OpenPdfInvoiceRenderer implements InvoicePdfRenderer {
    private static final String REGULAR_FONT_PATH = "liberation/LiberationSans-Regular.ttf";
    private static final String BOLD_FONT_PATH = "liberation/LiberationSans-Bold.ttf";
    private static final String ITALIC_FONT_PATH = "liberation/LiberationSans-Italic.ttf";

    private static final Color BRAND_GREEN = new Color(20, 107, 80);
    private static final Color SOFT_GREEN = new Color(232, 245, 238);
    private static final Color HEADER_FILL = new Color(244, 247, 245);
    private static final Color BORDER_GRAY = new Color(216, 226, 220);
    private static final Color TEXT_DARK = new Color(23, 37, 31);
    private static final Color TEXT_MUTED = new Color(95, 112, 103);

    private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final byte[] regularFontBytes;
    private final byte[] boldFontBytes;
    private final byte[] italicFontBytes;
    private final ZoneId timezone;

    public OpenPdfInvoiceRenderer(@Value("${garage.timezone:Asia/Ho_Chi_Minh}") String timezone) {
        this.regularFontBytes = readResource(REGULAR_FONT_PATH);
        this.boldFontBytes = readResource(BOLD_FONT_PATH);
        this.italicFontBytes = readResource(ITALIC_FONT_PATH);
        this.timezone = ZoneId.of(timezone == null || timezone.isBlank() ? "Asia/Ho_Chi_Minh" : timezone.trim());
    }

    @Override
    public byte[] render(DocumentData data) {
        var out = new ByteArrayOutputStream();
        try (var document = new Document(PageSize.A4, 36, 36, 36, 36)) {
            PdfWriter.getInstance(document, out);
            document.addTitle(nfc("Hóa đơn " + safe(data.invoiceCode())));
            document.addAuthor(nfc(safe(data.garageName())));
            document.open();

            var fonts = createFonts();
            addHeader(document, data, fonts);
            addDivider(document);
            addCustomerAndVehicleInfo(document, data, fonts);
            addItemsTable(document, data, fonts);
            addPaymentSummary(document, data, fonts);
            addFooterAndSignatures(document, data, fonts);
        } catch (DocumentException | IOException failure) {
            throw new IllegalStateException("Không thể tạo file PDF hóa đơn.", failure);
        }
        return out.toByteArray();
    }

    private void addHeader(Document document, DocumentData data, PdfFonts fonts) {
        var table = new PdfPTable(new float[]{1.25f, 1f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);

        var left = borderlessCell();
        left.addElement(paragraph(safe(data.garageName()).toUpperCase(VI_LOCALE), fonts.brand, Element.ALIGN_LEFT, 4));
        left.addElement(paragraph("Dịch vụ bảo dưỡng & sửa chữa ô tô, xe máy", fonts.muted, Element.ALIGN_LEFT, 2));
        if (!safe(data.garageHotline()).isEmpty()) {
            left.addElement(paragraph("Hotline: " + data.garageHotline(), fonts.muted, Element.ALIGN_LEFT, 0));
        }

        var right = borderlessCell();
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        right.addElement(paragraph("HÓA ĐƠN THANH TOÁN", fonts.title, Element.ALIGN_RIGHT, 4));
        right.addElement(paragraph("Mã hóa đơn: " + safe(data.invoiceCode()), fonts.bold, Element.ALIGN_RIGHT, 2));
        right.addElement(paragraph("Ngày phát hành: " + formatTime(data.issuedAt()), fonts.muted, Element.ALIGN_RIGHT, 4));

        var badgeTable = new PdfPTable(1);
        badgeTable.setWidthPercentage(55);
        badgeTable.setHorizontalAlignment(Element.ALIGN_RIGHT);
        var badge = new PdfPCell(new Phrase(nfc("ĐÃ THANH TOÁN"), fonts.badge));
        badge.setHorizontalAlignment(Element.ALIGN_CENTER);
        badge.setBackgroundColor(SOFT_GREEN);
        badge.setBorderColor(BRAND_GREEN);
        badge.setBorderWidth(0.75f);
        badge.setPaddingTop(4);
        badge.setPaddingBottom(5);
        badgeTable.addCell(badge);
        right.addElement(badgeTable);

        table.addCell(left);
        table.addCell(right);
        document.add(table);
    }

    private void addDivider(Document document) {
        var line = new PdfPTable(1);
        line.setWidthPercentage(100);
        line.setSpacingAfter(12);
        var cell = new PdfPCell();
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(BRAND_GREEN);
        cell.setBorderWidthBottom(1.2f);
        cell.setFixedHeight(2);
        line.addCell(cell);
        document.add(line);
    }

    private void addCustomerAndVehicleInfo(Document document, DocumentData data, PdfFonts fonts) {
        var order = data.order();
        var box = new PdfPTable(new float[]{1f, 1f});
        box.setWidthPercentage(100);
        box.setSpacingAfter(14);

        var customerCell = infoBoxCell();
        customerCell.addElement(paragraph("THÔNG TIN KHÁCH HÀNG", fonts.section, Element.ALIGN_LEFT, 6));
        addKeyValue(customerCell, "Khách hàng", safeOrDash(order.contactName()), fonts);
        addKeyValue(customerCell, "Số điện thoại", safeOrDash(order.contactPhone()), fonts);
        addKeyValue(customerCell, "Mã đặt lịch", safeOrDash(order.bookingCode()), fonts);
        addKeyValue(customerCell, "Phiếu sửa chữa", "#" + safe(data.repairOrderId()), fonts);

        var vehicleCell = infoBoxCell();
        vehicleCell.addElement(paragraph("THÔNG TIN PHƯƠNG TIỆN", fonts.section, Element.ALIGN_LEFT, 6));
        addKeyValue(vehicleCell, "Biển số", safeOrDash(order.plate()), fonts);
        addKeyValue(vehicleCell, "Loại xe", vehicleTypeLabel(order.vehicleType()), fonts);
        String brandModel = joinNonBlank(order.brand(), order.model());
        addKeyValue(vehicleCell, "Hãng / Mẫu xe", brandModel.isEmpty() ? "—" : brandModel, fonts);
        String odometer = order.odometerKm() == null
                ? "—"
                : NumberFormat.getIntegerInstance(VI_LOCALE).format(order.odometerKm()) + " km";
        addKeyValue(vehicleCell, "Số công-tơ-mét", odometer, fonts);

        box.addCell(customerCell);
        box.addCell(vehicleCell);
        document.add(box);
    }

    private void addItemsTable(Document document, DocumentData data, PdfFonts fonts) {
        document.add(paragraph("CHI TIẾT HẠNG MỤC ĐÃ CHỐT", fonts.section, Element.ALIGN_LEFT, 6));

        var table = new PdfPTable(new float[]{0.55f, 3.2f, 0.85f, 0.85f, 1.35f, 1.45f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.setSplitLate(false);
        table.setSpacingAfter(12);

        table.addCell(headerCell("STT", Element.ALIGN_CENTER, fonts));
        table.addCell(headerCell("Hạng mục", Element.ALIGN_LEFT, fonts));
        table.addCell(headerCell("ĐVT", Element.ALIGN_CENTER, fonts));
        table.addCell(headerCell("SL", Element.ALIGN_RIGHT, fonts));
        table.addCell(headerCell("Đơn giá", Element.ALIGN_RIGHT, fonts));
        table.addCell(headerCell("Thành tiền", Element.ALIGN_RIGHT, fonts));

        if (data.items().isEmpty()) {
            var empty = new PdfPCell(new Phrase(nfc("Hóa đơn không phát sinh hạng mục."), fonts.italic));
            empty.setColspan(6);
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(12);
            empty.setBorderColor(BORDER_GRAY);
            table.addCell(empty);
        } else {
            int index = 1;
            for (InvoiceLineReader.Line item : data.items()) {
                table.addCell(dataCell(Integer.toString(index++), Element.ALIGN_CENTER, fonts.regular));

                var descCell = new PdfPCell();
                descCell.setPaddingTop(6);
                descCell.setPaddingBottom(6);
                descCell.setPaddingLeft(7);
                descCell.setPaddingRight(7);
                descCell.setBorderColor(BORDER_GRAY);
                descCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                descCell.addElement(paragraph(safe(item.description()), fonts.boldSmall, Element.ALIGN_LEFT, 2));
                descCell.addElement(paragraph(lineTypeLabel(item.type()), fonts.smallMuted, Element.ALIGN_LEFT, 0));
                table.addCell(descCell);

                table.addCell(dataCell(safeOrDash(item.unit()), Element.ALIGN_CENTER, fonts.regular));
                table.addCell(dataCell(formatQuantity(item.quantity()), Element.ALIGN_RIGHT, fonts.regular));
                table.addCell(dataCell(formatMoney(item.unitPrice()), Element.ALIGN_RIGHT, fonts.regular));
                table.addCell(dataCell(formatMoney(item.lineTotal()), Element.ALIGN_RIGHT, fonts.boldSmall));
            }
        }
        document.add(table);
    }

    private void addPaymentSummary(Document document, DocumentData data, PdfFonts fonts) {
        var wrapper = new PdfPTable(new float[]{1.1f, 1f});
        wrapper.setWidthPercentage(100);
        wrapper.setKeepTogether(true);
        wrapper.setSpacingAfter(20);

        var paymentInfo = infoBoxCell();
        paymentInfo.addElement(paragraph("THÔNG TIN THANH TOÁN", fonts.section, Element.ALIGN_LEFT, 6));
        addKeyValue(paymentInfo, "Phương thức", paymentMethodLabel(data.paymentMethod()), fonts);
        addKeyValue(paymentInfo, "Người thu", safeOrDash(data.paidByDisplayName()), fonts);
        addKeyValue(paymentInfo, "Thời điểm thu", formatTime(data.paidAt()), fonts);

        var totalBox = new PdfPCell();
        totalBox.setBackgroundColor(SOFT_GREEN);
        totalBox.setBorderColor(BRAND_GREEN);
        totalBox.setBorderWidth(0.75f);
        totalBox.setPadding(10);
        totalBox.setVerticalAlignment(Element.ALIGN_MIDDLE);

        var totalsTable = new PdfPTable(new float[]{1f, 1.15f});
        totalsTable.setWidthPercentage(100);
        addSummaryRow(totalsTable, "Tổng hóa đơn", formatMoney(data.totalAmount()), fonts.bold, fonts.totalValue);
        addSummaryRow(totalsTable, "Đã thanh toán", formatMoney(data.paidAmount()), fonts.muted, fonts.bold);
        totalBox.addElement(totalsTable);

        wrapper.addCell(paymentInfo);
        wrapper.addCell(totalBox);
        document.add(wrapper);
    }

    private void addFooterAndSignatures(Document document, DocumentData data, PdfFonts fonts) {
        var sigTable = new PdfPTable(new float[]{1f, 1f});
        sigTable.setWidthPercentage(100);
        sigTable.setKeepTogether(true);
        sigTable.setSpacingAfter(14);

        var customerSig = borderlessCell();
        customerSig.addElement(paragraph("Khách hàng", fonts.bold, Element.ALIGN_CENTER, 2));
        customerSig.addElement(paragraph("(Ký, ghi rõ họ tên)", fonts.italic, Element.ALIGN_CENTER, 42));
        customerSig.addElement(paragraph(safe(data.order().contactName()), fonts.regular, Element.ALIGN_CENTER, 0));

        var staffSig = borderlessCell();
        staffSig.addElement(paragraph("Nhân viên thu ngân", fonts.bold, Element.ALIGN_CENTER, 2));
        staffSig.addElement(paragraph("(Ký, ghi rõ họ tên)", fonts.italic, Element.ALIGN_CENTER, 42));
        staffSig.addElement(paragraph(safe(data.paidByDisplayName()), fonts.regular, Element.ALIGN_CENTER, 0));

        sigTable.addCell(customerSig);
        sigTable.addCell(staffSig);
        document.add(sigTable);

        var note = paragraph(
                "Chứng từ thanh toán nội bộ — không thay thế hóa đơn điện tử GTGT (VAT). Cảm ơn quý khách đã sử dụng dịch vụ!",
                fonts.italic, Element.ALIGN_CENTER, 0);
        document.add(note);
    }

    private PdfFonts createFonts() throws DocumentException, IOException {
        BaseFont regular = BaseFont.createFont("LiberationSans-Regular.ttf", BaseFont.IDENTITY_H,
                BaseFont.EMBEDDED, false, regularFontBytes, null);
        BaseFont bold = BaseFont.createFont("LiberationSans-Bold.ttf", BaseFont.IDENTITY_H,
                BaseFont.EMBEDDED, false, boldFontBytes, null);
        BaseFont italic = BaseFont.createFont("LiberationSans-Italic.ttf", BaseFont.IDENTITY_H,
                BaseFont.EMBEDDED, false, italicFontBytes, null);
        return new PdfFonts(
                new Font(bold, 16f, Font.NORMAL, BRAND_GREEN),
                new Font(bold, 14f, Font.NORMAL, TEXT_DARK),
                new Font(bold, 9.5f, Font.NORMAL, BRAND_GREEN),
                new Font(bold, 9f, Font.NORMAL, BRAND_GREEN),
                new Font(regular, 9.5f, Font.NORMAL, TEXT_DARK),
                new Font(bold, 9.5f, Font.NORMAL, TEXT_DARK),
                new Font(bold, 9f, Font.NORMAL, TEXT_DARK),
                new Font(regular, 8.8f, Font.NORMAL, TEXT_MUTED),
                new Font(regular, 8f, Font.NORMAL, TEXT_MUTED),
                new Font(italic, 8.5f, Font.NORMAL, TEXT_MUTED),
                new Font(bold, 12.5f, Font.NORMAL, BRAND_GREEN)
        );
    }

    private static void addKeyValue(PdfPCell container, String label, String value, PdfFonts fonts) {
        var row = new PdfPTable(new float[]{0.95f, 1.35f});
        row.setWidthPercentage(100);
        row.setSpacingAfter(2.5f);

        var labelCell = borderlessCell();
        labelCell.setPadding(1);
        labelCell.addElement(new Phrase(nfc(label + ":"), fonts.muted));

        var valueCell = borderlessCell();
        valueCell.setPadding(1);
        valueCell.addElement(new Phrase(nfc(value), fonts.boldSmall));

        row.addCell(labelCell);
        row.addCell(valueCell);
        container.addElement(row);
    }

    private static void addSummaryRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        var left = borderlessCell();
        left.setPaddingTop(4);
        left.setPaddingBottom(4);
        left.addElement(new Phrase(nfc(label), labelFont));

        var right = borderlessCell();
        right.setPaddingTop(4);
        right.setPaddingBottom(4);
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        right.addElement(paragraph(value, valueFont, Element.ALIGN_RIGHT, 0));

        table.addCell(left);
        table.addCell(right);
    }

    private static PdfPCell borderlessCell() {
        var cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2);
        return cell;
    }

    private static PdfPCell infoBoxCell() {
        var cell = new PdfPCell();
        cell.setBorderColor(BORDER_GRAY);
        cell.setBorderWidth(0.75f);
        cell.setPadding(9);
        return cell;
    }

    private static PdfPCell headerCell(String text, int alignment, PdfFonts fonts) {
        var cell = new PdfPCell(new Phrase(nfc(text), fonts.boldSmall));
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setBackgroundColor(HEADER_FILL);
        cell.setBorderColor(BORDER_GRAY);
        cell.setPaddingTop(7);
        cell.setPaddingBottom(7);
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        return cell;
    }

    private static PdfPCell dataCell(String text, int alignment, Font font) {
        var cell = new PdfPCell(new Phrase(nfc(text), font));
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setBorderColor(BORDER_GRAY);
        cell.setPaddingTop(6);
        cell.setPaddingBottom(6);
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        return cell;
    }

    private static Paragraph paragraph(String text, Font font, int alignment, float spacingAfter) {
        var p = new Paragraph(nfc(text), font);
        p.setAlignment(alignment);
        p.setSpacingAfter(spacingAfter);
        return p;
    }

    private String formatTime(OffsetDateTime value) {
        if (value == null) return "—";
        return TIME_FORMAT.format(value.atZoneSameInstant(timezone));
    }

    private static String formatMoney(long amount) {
        return NumberFormat.getIntegerInstance(VI_LOCALE).format(amount) + " VND";
    }

    private static String formatQuantity(String raw) {
        if (raw == null || raw.isBlank()) return "0";
        try {
            return new BigDecimal(raw.trim()).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ignored) {
            return raw.trim();
        }
    }

    private static String paymentMethodLabel(String method) {
        if (method == null) return "—";
        return switch (method) {
            case "CASH" -> "Tiền mặt";
            case "BANK_TRANSFER" -> "Chuyển khoản";
            case "NO_CHARGE" -> "Miễn phí";
            default -> method;
        };
    }

    private static String vehicleTypeLabel(String type) {
        if (type == null) return "—";
        return switch (type) {
            case "CAR" -> "Ô tô";
            case "MOTORBIKE" -> "Xe máy";
            default -> type;
        };
    }

    private static String lineTypeLabel(String type) {
        if ("LABOR".equals(type)) return "Công việc";
        if ("PART".equals(type)) return "Phụ tùng";
        return safe(type);
    }

    private static String joinNonBlank(String first, String second) {
        String a = safe(first);
        String b = safe(second);
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a + " " + b;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeOrDash(String value) {
        String trimmed = safe(value);
        return trimmed.isEmpty() ? "—" : trimmed;
    }

    private static String nfc(String text) {
        return text == null ? "" : Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    private static byte[] readResource(String classpathLocation) {
        try (InputStream stream = OpenPdfInvoiceRenderer.class.getClassLoader().getResourceAsStream(classpathLocation)) {
            if (stream == null) {
                throw new IllegalStateException("Không tìm thấy font PDF: " + classpathLocation);
            }
            return stream.readAllBytes();
        } catch (IOException failure) {
            throw new IllegalStateException("Không thể nạp font PDF: " + classpathLocation, failure);
        }
    }

    private record PdfFonts(
            Font brand,
            Font title,
            Font section,
            Font badge,
            Font regular,
            Font bold,
            Font boldSmall,
            Font muted,
            Font smallMuted,
            Font italic,
            Font totalValue
    ) { }
}
