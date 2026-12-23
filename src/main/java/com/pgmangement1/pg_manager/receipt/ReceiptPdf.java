package com.pgmangement1.pg_manager.receipt;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.pgmangement1.pg_manager.dto.ReceiptData;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Draws the receipt as a PDF. Needs no database, so it can be tested on its own. */
public final class ReceiptPdf {

    private static final Color BLUE = new Color(0x1d, 0x3b, 0x8f);
    private static final Color LIGHT_BLUE = new Color(0xee, 0xf2, 0xff);
    private static final Color GREY = new Color(0x6b, 0x72, 0x80);
    private static final Color LINE = new Color(0xe5, 0xe7, 0xeb);
    private static final Color GREEN = new Color(0x1a, 0x7f, 0x37);
    private static final Color AMBER = new Color(0xb4, 0x53, 0x09);
    private static final Color RED = new Color(0xc0, 0x26, 0x2d);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private record Row(String key, String value, Color color) {
    }

    private ReceiptPdf() {
    }

    public static byte[] render(ReceiptData r) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A5, 26, 26, 26, 26);
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Payment receipt " + r.receiptNo());
            doc.addAuthor(safe(r.pgName()));
            doc.open();

            doc.add(header(r));
            doc.add(titleRow(r));
            doc.add(amountBox(r));

            doc.add(section("Received from", new Row[]{
                    new Row("Name", safe(r.tenantName()), null),
                    new Row("Mobile", safe(r.tenantPhone()), null),
                    new Row("Room", safe(r.roomNumber()), null)}));

            String when = r.paidDate().format(DATE)
                    + (r.recordedAt() == null ? "" : ", " + r.recordedAt().format(TIME));
            String method = r.modeLabel()
                    + (r.referenceNo() == null || r.referenceNo().isBlank() ? "" : " (Ref: " + safe(r.referenceNo()) + ")");
            doc.add(section("Payment details", new Row[]{
                    new Row("Payment date", when, null),
                    new Row("Payment method", method, null),
                    new Row("Rent for", r.rentMonth().format(MONTH), null)}));

            doc.add(section("Rent summary", new Row[]{
                    new Row("Rent for the month", inr(r.monthlyRent()), null),
                    new Row("Paid earlier", inr(r.previouslyPaid()), null),
                    new Row("Paid now", inr(r.amount()), null),
                    new Row("Balance pending", inr(r.remaining()), r.fullyPaid() ? GREEN : RED)}));

            doc.add(signature(r));
            doc.add(footer(r));

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the receipt PDF", e);
        }
    }

    // ---------- pieces ----------

    private static PdfPTable header(ReceiptData r) throws Exception {
        Image logo = logo(r.logo());
        PdfPTable table = logo == null ? new PdfPTable(new float[]{1f}) : new PdfPTable(new float[]{1.1f, 4f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);

        if (logo != null) {
            logo.scaleToFit(46, 46);
            PdfPCell logoCell = new PdfPCell();
            logoCell.addElement(logo);
            style(logoCell, BLUE, 10);
            table.addCell(logoCell);
        }

        PdfPCell text = new PdfPCell();
        style(text, BLUE, 10);
        text.addElement(new Paragraph(safe(r.pgName()), font(17, Font.BOLD, Color.WHITE)));
        if (r.pgAddress() != null && !r.pgAddress().isBlank()) {
            text.addElement(new Paragraph(safe(r.pgAddress()), font(8.5f, Font.NORMAL, Color.WHITE)));
        }
        if (r.pgPhone() != null && !r.pgPhone().isBlank()) {
            text.addElement(new Paragraph("Contact: " + safe(r.pgPhone()), font(8.5f, Font.NORMAL, Color.WHITE)));
        }
        table.addCell(text);
        return table;
    }

    private static PdfPTable titleRow(ReceiptData r) {
        PdfPTable table = new PdfPTable(new float[]{1f, 1f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(8);

        PdfPCell left = new PdfPCell(new Paragraph("PAYMENT RECEIPT", font(12, Font.BOLD, BLUE)));
        left.setBorder(Rectangle.NO_BORDER);
        left.setPadding(2);
        table.addCell(left);

        PdfPCell right = new PdfPCell();
        right.setBorder(Rectangle.NO_BORDER);
        right.setPadding(2);
        Paragraph label = new Paragraph("Receipt No.", font(7.5f, Font.NORMAL, GREY));
        label.setAlignment(Element.ALIGN_RIGHT);
        Paragraph number = new Paragraph(r.receiptNo(), font(11, Font.BOLD, Color.BLACK));
        number.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(label);
        right.addElement(number);
        table.addCell(right);
        return table;
    }

    private static PdfPTable amountBox(ReceiptData r) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);

        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(LIGHT_BLUE);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(10);

        Paragraph label = new Paragraph("AMOUNT RECEIVED", font(8, Font.NORMAL, GREY));
        label.setAlignment(Element.ALIGN_CENTER);
        Paragraph amount = new Paragraph(inr(r.amount()), font(24, Font.BOLD, BLUE));
        amount.setAlignment(Element.ALIGN_CENTER);
        Paragraph status = new Paragraph(r.statusLabel(), font(10, Font.BOLD, r.fullyPaid() ? GREEN : AMBER));
        status.setAlignment(Element.ALIGN_CENTER);
        status.setSpacingBefore(2);

        cell.addElement(label);
        cell.addElement(amount);
        cell.addElement(status);
        table.addCell(cell);
        return table;
    }

    private static PdfPTable section(String heading, Row[] rows) {
        PdfPTable table = new PdfPTable(new float[]{1.4f, 2.6f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(8);

        PdfPCell head = new PdfPCell(new Paragraph(heading.toUpperCase(Locale.ROOT), font(8.5f, Font.BOLD, BLUE)));
        head.setColspan(2);
        head.setBorder(Rectangle.BOTTOM);
        head.setBorderColor(BLUE);
        head.setBorderWidth(1f);
        head.setPaddingLeft(0);
        head.setPaddingBottom(3);
        table.addCell(head);

        for (Row row : rows) {
            PdfPCell key = new PdfPCell(new Paragraph(row.key(), font(9, Font.NORMAL, GREY)));
            PdfPCell value = new PdfPCell(new Paragraph(row.value(),
                    font(9.5f, Font.BOLD, row.color() == null ? Color.BLACK : row.color())));
            for (PdfPCell cell : new PdfPCell[]{key, value}) {
                cell.setBorder(Rectangle.BOTTOM);
                cell.setBorderColor(LINE);
                cell.setBorderWidth(0.5f);
                cell.setPaddingLeft(0);
                cell.setPaddingTop(4);
                cell.setPaddingBottom(4);
            }
            table.addCell(key);
            table.addCell(value);
        }
        return table;
    }

    private static PdfPTable signature(ReceiptData r) {
        PdfPTable table = new PdfPTable(new float[]{4f, 1f, 4f});
        table.setWidthPercentage(100);
        table.setSpacingBefore(18);
        table.setSpacingAfter(8);

        String owner = r.ownerName() == null || r.ownerName().isBlank() ? "Owner" : safe(r.ownerName());
        table.addCell(signatureCell("Received by: " + owner, true));
        table.addCell(signatureCell("", false));
        table.addCell(signatureCell("Authorised signature", true));
        return table;
    }

    private static PdfPCell signatureCell(String text, boolean line) {
        PdfPCell cell = new PdfPCell(new Paragraph(text, font(8.5f, Font.NORMAL, GREY)));
        cell.setBorder(line ? Rectangle.TOP : Rectangle.NO_BORDER);
        cell.setBorderColor(GREY);
        cell.setBorderWidth(0.7f);
        cell.setPaddingTop(4);
        cell.setPaddingLeft(0);
        cell.setMinimumHeight(30);
        return cell;
    }

    private static Paragraph footer(ReceiptData r) {
        Paragraph p = new Paragraph("Computer-generated receipt " + r.receiptNo()
                + ". Please keep it for your records.", font(7.5f, Font.NORMAL, GREY));
        p.setAlignment(Element.ALIGN_CENTER);
        return p;
    }

    // ---------- helpers ----------

    private static void style(PdfPCell cell, Color background, float padding) {
        cell.setBackgroundColor(background);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(padding);
    }

    private static Font font(float size, int style, Color color) {
        return FontFactory.getFont(FontFactory.HELVETICA, size, style, color);
    }

    private static Image logo(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return Image.getInstance(bytes);
        } catch (Exception e) {
            return null; // a broken logo file must never stop a receipt
        }
    }

    /** The built-in PDF fonts only know Western letters: anything else becomes "?" instead of vanishing. */
    static String safe(String text) {
        if (text == null || text.isBlank()) {
            return "-";
        }
        CharsetEncoder encoder = Charset.forName("windows-1252").newEncoder();
        StringBuilder clean = new StringBuilder();
        for (char c : text.toCharArray()) {
            clean.append(encoder.canEncode(c) ? c : '?');
        }
        return clean.toString();
    }

    /** Rs 1,23,456 with Indian grouping; paise only when there are some. */
    public static String inr(BigDecimal value) {
        BigDecimal amount = (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
        boolean negative = amount.signum() < 0;
        String[] parts = amount.abs().toPlainString().split("\\.");

        String whole = parts[0];
        String grouped;
        if (whole.length() <= 3) {
            grouped = whole;
        } else {
            String last3 = whole.substring(whole.length() - 3);
            String rest = whole.substring(0, whole.length() - 3);
            StringBuilder sb = new StringBuilder();
            int i = rest.length();
            while (i > 2) {
                sb.insert(0, "," + rest.substring(i - 2, i));
                i -= 2;
            }
            sb.insert(0, rest.substring(0, i));
            grouped = sb + "," + last3;
        }
        String paise = parts[1];
        return (negative ? "-" : "") + "Rs " + grouped + ("00".equals(paise) ? "" : "." + paise);
    }
}