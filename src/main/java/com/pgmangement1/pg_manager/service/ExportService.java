package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.entity.Payment;
import com.pgmangement1.pg_manager.entity.RentDue;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.repository.PaymentRepository;
import com.pgmangement1.pg_manager.repository.RentDueRepository;
import com.pgmangement1.pg_manager.repository.TenantRepository;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExportService {

    public record ExportFile(String fileName, byte[] content) {
    }

    private record Snapshot(List<Tenant> tenants, List<RentDue> dues, List<Payment> payments,
                            Map<Long, List<Payment>> paymentsByDue) {
    }

    private record Summary(BigDecimal billed, BigDecimal paid, BigDecimal pending, String status) {
    }

    private interface SheetsWriter {
        void write(Workbook workbook, Styles styles);
    }

    private final TenantRepository tenantRepository;
    private final RentDueRepository rentDueRepository;
    private final PaymentRepository paymentRepository;
    private final PgService pgService;

    public ExportService(TenantRepository tenantRepository,
                         RentDueRepository rentDueRepository,
                         PaymentRepository paymentRepository,
                         PgService pgService) {
        this.tenantRepository = tenantRepository;
        this.rentDueRepository = rentDueRepository;
        this.paymentRepository = paymentRepository;
        this.pgService = pgService;
    }

    // ---------- the four exports ----------

    public ExportFile tenants() {
        Snapshot s = load();
        return build(prefix() + "-tenants-" + LocalDate.now() + ".xlsx",
                (wb, st) -> writeTenants(wb, st, s, s.tenants()));
    }

    public ExportFile everything() {
        Snapshot s = load();
        return build(prefix() + "-all-data-" + LocalDate.now() + ".xlsx", (wb, st) -> {
            writeTenants(wb, st, s, s.tenants());
            writeRent(wb, st, s, s.dues());
            writePayments(wb, st, s.payments());
        });
    }

    public ExportFile rent(String month, boolean pendingOnly) {
        Snapshot s = load();
        List<RentDue> chosen = s.dues();
        String label = "all";

        if (month != null && !month.isBlank()) {
            YearMonth ym;
            try {
                ym = YearMonth.parse(month.trim());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Month must look like 2026-12");
            }
            LocalDate first = ym.atDay(1);
            chosen = chosen.stream().filter(d -> d.getRentMonth().equals(first)).toList();
            label = ym.toString();
        }
        if (pendingOnly) {
            chosen = chosen.stream().filter(d -> pendingOf(d, s).signum() > 0).toList();
            label = label + "-pending";
        }

        List<RentDue> rows = chosen;
        Set<Long> ids = rows.stream().map(RentDue::getId).collect(Collectors.toSet());
        List<Payment> payments = s.payments().stream()
                .filter(p -> ids.contains(p.getRentDue().getId()))
                .toList();

        return build(prefix() + "-rent-" + label + "-" + LocalDate.now() + ".xlsx", (wb, st) -> {
            writeRent(wb, st, s, rows);
            writePayments(wb, st, payments);
        });
    }

    public ExportFile tenant(Long id) {
        Snapshot s = load();
        // the snapshot only holds the selected PG, so a tenant of another PG is simply "not found"
        Tenant tenant = s.tenants().stream()
                .filter(t -> id.equals(t.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found in this PG"));
        List<RentDue> dues = s.dues().stream()
                .filter(d -> id.equals(d.getTenant().getId()))
                .toList();
        List<Payment> payments = s.payments().stream()
                .filter(p -> id.equals(p.getRentDue().getTenant().getId()))
                .toList();
        Summary summary = summarize(dues, s, LocalDate.now());

        String slug = slug(tenant.getName());
        String fileName = prefix() + "-tenant-" + (slug.isEmpty() ? "record" : slug) + "-" + LocalDate.now() + ".xlsx";

        return build(fileName, (wb, st) -> {
            writeTenantDetail(wb, st, tenant, summary);
            writeRent(wb, st, s, dues);
            writePayments(wb, st, payments);
        });
    }

    // ---------- loading and calculations ----------

    private Snapshot load() {
        Long pgId = pgService.currentId();
        List<Payment> payments = paymentRepository.findByRentDueTenantRoomPgId(pgId);
        Map<Long, List<Payment>> byDue = new HashMap<>();
        for (Payment p : payments) {
            byDue.computeIfAbsent(p.getRentDue().getId(), k -> new ArrayList<>()).add(p);
        }
        return new Snapshot(
                tenantRepository.findByRoomPgId(pgId),
                rentDueRepository.findByTenantRoomPgIdOrderByDueDateAscIdAsc(pgId),
                payments,
                byDue);
    }

    private String prefix() {
        String slug = slug(pgService.current().getName());
        return slug.isEmpty() ? "pg" : slug;
    }

    private static String slug(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }

    private BigDecimal paidOf(RentDue due, Snapshot s) {
        BigDecimal total = BigDecimal.ZERO;
        for (Payment p : s.paymentsByDue().getOrDefault(due.getId(), List.of())) {
            total = total.add(p.getAmount());
        }
        return total;
    }

    private BigDecimal pendingOf(RentDue due, Snapshot s) {
        return due.getAmountDue().subtract(paidOf(due, s)).max(BigDecimal.ZERO);
    }

    private String statusOf(RentDue due, BigDecimal paid, BigDecimal pending, LocalDate today) {
        if (pending.signum() == 0) {
            return "PAID";
        }
        if (due.getDueDate().isBefore(today)) {
            return "OVERDUE";
        }
        if (paid.signum() > 0) {
            return "PARTIAL";
        }
        return "DUE";
    }

    private Summary summarize(List<RentDue> dues, Snapshot s, LocalDate today) {
        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        boolean overdue = false;
        boolean partial = false;

        for (RentDue due : dues) {
            BigDecimal p = paidOf(due, s);
            BigDecimal pend = due.getAmountDue().subtract(p).max(BigDecimal.ZERO);
            billed = billed.add(due.getAmountDue());
            paid = paid.add(p);
            pending = pending.add(pend);
            if (pend.signum() > 0) {
                if (due.getDueDate().isBefore(today)) {
                    overdue = true;
                } else if (p.signum() > 0) {
                    partial = true;
                }
            }
        }

        String status;
        if (dues.isEmpty()) {
            status = "No rent yet";
        } else if (pending.signum() == 0) {
            status = "Paid up";
        } else if (overdue) {
            status = "Overdue";
        } else if (partial) {
            status = "Partial";
        } else {
            status = "Due";
        }
        return new Summary(billed, paid, pending, status);
    }

    // ---------- sheets ----------

    private void writeTenants(Workbook wb, Styles st, Snapshot s, List<Tenant> tenants) {
        String[] headers = {"Sr. no.", "Tenant name", "Mobile number", "Room", "Tenant status", "Joining date",
                "Leaving date", "Monthly rent (₹)", "Rent due day", "Deposit (₹)", "Deposit kept (₹)",
                "Deduction reason", "Deposit refunded (₹)", "Refund date", "Total rent billed (₹)",
                "Total paid (₹)", "Pending (₹)", "Payment status", "ID proof number", "Guardian name",
                "Guardian mobile"};
        int[] widths = {7, 24, 16, 9, 13, 14, 14, 16, 11, 14, 15, 24, 18, 14, 19, 14, 14, 15, 20, 22, 16};
        Sheet sheet = newSheet(wb, st, "Tenants", headers, widths);

        Map<Long, List<RentDue>> duesByTenant = s.dues().stream()
                .collect(Collectors.groupingBy(d -> d.getTenant().getId()));

        List<Tenant> sorted = new ArrayList<>(tenants);
        sorted.sort(Comparator.comparing((Tenant t) -> t.getLeaveDate() != null)
                .thenComparing(t -> t.getName() == null ? "" : t.getName().toLowerCase(Locale.ROOT)));

        LocalDate today = LocalDate.now();
        BigDecimal sumBilled = BigDecimal.ZERO;
        BigDecimal sumPaid = BigDecimal.ZERO;
        BigDecimal sumPending = BigDecimal.ZERO;
        int rowNo = 1;

        for (Tenant t : sorted) {
            Summary sum = summarize(duesByTenant.getOrDefault(t.getId(), List.of()), s, today);
            Row r = sheet.createRow(rowNo);

            whole(r, 0, rowNo, st.whole);
            text(r, 1, t.getName(), st.text);
            text(r, 2, t.getPhone(), st.center);
            text(r, 3, t.getRoom() == null ? "" : t.getRoom().getRoomNumber(), st.center);
            text(r, 4, t.getLeaveDate() == null ? "Current" : "Past", st.center);
            date(r, 5, t.getJoinDate(), st.date);
            date(r, 6, t.getLeaveDate(), st.date);
            money(r, 7, t.getMonthlyRent(), st.money);
            whole(r, 8, t.getRentDueDay(), st.whole);
            money(r, 9, t.getDepositAmount(), st.money);
            money(r, 10, t.getDepositDeduction(), st.money);
            text(r, 11, t.getDeductionReason(), st.text);
            money(r, 12, t.getRefundAmount(), st.money);
            date(r, 13, t.getRefundDate(), st.date);
            money(r, 14, sum.billed(), st.money);
            money(r, 15, sum.paid(), st.money);
            money(r, 16, sum.pending(), st.money);
            text(r, 17, sum.status(), statusStyle(st, sum.status()));
            text(r, 18, t.getIdProofNumber(), st.text);
            text(r, 19, t.getGuardianName(), st.text);
            text(r, 20, t.getGuardianPhone(), st.center);

            sumBilled = sumBilled.add(sum.billed());
            sumPaid = sumPaid.add(sum.paid());
            sumPending = sumPending.add(sum.pending());
            rowNo++;
        }

        finish(sheet, rowNo - 1, headers.length);
        if (rowNo > 1) {
            Map<Integer, BigDecimal> sums = new LinkedHashMap<>();
            sums.put(14, sumBilled);
            sums.put(15, sumPaid);
            sums.put(16, sumPending);
            totals(sheet, rowNo + 1, 1, st, sums);
        }
    }

    private void writeRent(Workbook wb, Styles st, Snapshot s, List<RentDue> dues) {
        String[] headers = {"Tenant name", "Mobile number", "Room", "Billing month", "Due date",
                "Rent amount (₹)", "Paid (₹)", "Pending (₹)", "Status", "Last payment date",
                "Payment mode(s)", "Reference(s)"};
        int[] widths = {24, 16, 9, 14, 14, 17, 14, 14, 12, 17, 18, 26};
        Sheet sheet = newSheet(wb, st, "Rent records", headers, widths);

        List<RentDue> sorted = new ArrayList<>(dues);
        sorted.sort(Comparator.comparing(RentDue::getRentMonth, Comparator.reverseOrder())
                .thenComparing(d -> d.getTenant().getName() == null ? ""
                        : d.getTenant().getName().toLowerCase(Locale.ROOT)));

        LocalDate today = LocalDate.now();
        BigDecimal sumRent = BigDecimal.ZERO;
        BigDecimal sumPaid = BigDecimal.ZERO;
        BigDecimal sumPending = BigDecimal.ZERO;
        int rowNo = 1;

        for (RentDue due : sorted) {
            Tenant t = due.getTenant();
            List<Payment> ps = s.paymentsByDue().getOrDefault(due.getId(), List.of());
            BigDecimal paid = paidOf(due, s);
            BigDecimal pending = due.getAmountDue().subtract(paid).max(BigDecimal.ZERO);
            String status = statusOf(due, paid, pending, today);

            LocalDate last = ps.stream().map(Payment::getPaidDate).filter(Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
            String modes = ps.stream().map(Payment::getPaymentMode).filter(Objects::nonNull)
                    .distinct().collect(Collectors.joining(", "));
            String refs = ps.stream().map(Payment::getReferenceNo)
                    .filter(x -> x != null && !x.isBlank()).collect(Collectors.joining(", "));

            Row r = sheet.createRow(rowNo);
            text(r, 0, t.getName(), st.text);
            text(r, 1, t.getPhone(), st.center);
            text(r, 2, t.getRoom() == null ? "" : t.getRoom().getRoomNumber(), st.center);
            date(r, 3, due.getRentMonth(), st.month);
            date(r, 4, due.getDueDate(), st.date);
            money(r, 5, due.getAmountDue(), st.money);
            money(r, 6, paid, st.money);
            money(r, 7, pending, st.money);
            text(r, 8, status, statusStyle(st, status));
            date(r, 9, last, st.date);
            text(r, 10, modes, st.center);
            text(r, 11, refs, st.text);

            sumRent = sumRent.add(due.getAmountDue());
            sumPaid = sumPaid.add(paid);
            sumPending = sumPending.add(pending);
            rowNo++;
        }

        finish(sheet, rowNo - 1, headers.length);
        if (rowNo > 1) {
            Map<Integer, BigDecimal> sums = new LinkedHashMap<>();
            sums.put(5, sumRent);
            sums.put(6, sumPaid);
            sums.put(7, sumPending);
            totals(sheet, rowNo + 1, 0, st, sums);
        }
    }

    private void writePayments(Workbook wb, Styles st, List<Payment> payments) {
        String[] headers = {"Receipt no.", "Payment date", "Tenant name", "Mobile number", "Room",
                "For month", "Amount (₹)", "Mode", "Reference"};
        int[] widths = {13, 15, 24, 16, 9, 14, 16, 11, 26};
        Sheet sheet = newSheet(wb, st, "Payments", headers, widths);

        List<Payment> sorted = new ArrayList<>(payments);
        sorted.sort(Comparator.comparing(Payment::getPaidDate,
                        Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
                .thenComparing(Payment::getId, Comparator.reverseOrder()));

        BigDecimal sumAmount = BigDecimal.ZERO;
        int rowNo = 1;

        for (Payment p : sorted) {
            Tenant t = p.getRentDue().getTenant();
            Row r = sheet.createRow(rowNo);
            text(r, 0, "R" + String.format("%05d", p.getId()), st.center);
            date(r, 1, p.getPaidDate(), st.date);
            text(r, 2, t.getName(), st.text);
            text(r, 3, t.getPhone(), st.center);
            text(r, 4, t.getRoom() == null ? "" : t.getRoom().getRoomNumber(), st.center);
            date(r, 5, p.getRentDue().getRentMonth(), st.month);
            money(r, 6, p.getAmount(), st.money);
            text(r, 7, p.getPaymentMode(), st.center);
            text(r, 8, p.getReferenceNo(), st.text);

            sumAmount = sumAmount.add(p.getAmount());
            rowNo++;
        }

        finish(sheet, rowNo - 1, headers.length);
        if (rowNo > 1) {
            Map<Integer, BigDecimal> sums = new LinkedHashMap<>();
            sums.put(6, sumAmount);
            totals(sheet, rowNo + 1, 2, st, sums);
        }
    }

    private void writeTenantDetail(Workbook wb, Styles st, Tenant t, Summary sum) {
        Sheet sheet = wb.createSheet("Tenant");
        sheet.setColumnWidth(0, 28 * 256);
        sheet.setColumnWidth(1, 36 * 256);

        Row head = sheet.createRow(0);
        head.setHeightInPoints(26);
        text(head, 0, "Field", st.header);
        text(head, 1, "Value", st.header);

        int[] next = {1};
        pair(sheet, next, st, "PG", pgService.current().getName());
        pair(sheet, next, st, "Tenant name", t.getName());
        pair(sheet, next, st, "Mobile number", t.getPhone());
        pair(sheet, next, st, "Room", t.getRoom() == null ? "" : t.getRoom().getRoomNumber());
        pair(sheet, next, st, "Tenant status", t.getLeaveDate() == null ? "Current" : "Past");
        pair(sheet, next, st, "Joining date", t.getJoinDate());
        pair(sheet, next, st, "Leaving date", t.getLeaveDate());
        pair(sheet, next, st, "Monthly rent (₹)", t.getMonthlyRent());
        pair(sheet, next, st, "Rent due day", t.getRentDueDay());
        pair(sheet, next, st, "Deposit collected (₹)", t.getDepositAmount());
        pair(sheet, next, st, "Deposit kept (₹)", t.getDepositDeduction());
        pair(sheet, next, st, "Deduction reason", t.getDeductionReason());
        pair(sheet, next, st, "Deposit refunded (₹)", t.getRefundAmount());
        pair(sheet, next, st, "Refund date", t.getRefundDate());
        pair(sheet, next, st, "ID proof number", t.getIdProofNumber());
        pair(sheet, next, st, "Guardian name", t.getGuardianName());
        pair(sheet, next, st, "Guardian mobile", t.getGuardianPhone());
        pair(sheet, next, st, "Total rent billed (₹)", sum.billed());
        pair(sheet, next, st, "Total paid (₹)", sum.paid());
        pair(sheet, next, st, "Pending (₹)", sum.pending());
        pair(sheet, next, st, "Payment status", sum.status());
    }

    private void pair(Sheet sheet, int[] next, Styles st, String label, Object value) {
        Row row = sheet.createRow(next[0]++);
        text(row, 0, label, st.label);
        Cell cell = row.createCell(1);

        if (value instanceof LocalDate d) {
            cell.setCellValue(Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant()));
            cell.setCellStyle(st.kvDate);
        } else if (value instanceof BigDecimal b) {
            cell.setCellValue(b.doubleValue());
            cell.setCellStyle(st.kvMoney);
        } else if (value instanceof Integer i) {
            cell.setCellValue(i);
            cell.setCellStyle(st.kvText);
        } else {
            if (value != null) {
                cell.setCellValue(value.toString());
            }
            cell.setCellStyle(st.kvText);
        }
    }

    // ---------- workbook helpers ----------

    private ExportFile build(String fileName, SheetsWriter writer) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writer.write(workbook, new Styles(workbook));
            workbook.write(out);
            return new ExportFile(fileName, out.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Could not create the Excel file: " + e.getMessage(), e);
        }
    }

    private Sheet newSheet(Workbook wb, Styles st, String name, String[] headers, int[] widths) {
        Sheet sheet = wb.createSheet(name);
        Row head = sheet.createRow(0);
        head.setHeightInPoints(32);
        for (int i = 0; i < headers.length; i++) {
            text(head, i, headers[i], st.header);
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        sheet.createFreezePane(0, 1);
        return sheet;
    }

    private static void finish(Sheet sheet, int lastDataRow, int columns) {
        if (lastDataRow >= 1) {
            sheet.setAutoFilter(new CellRangeAddress(0, lastDataRow, 0, columns - 1));
        }
        sheet.setFitToPage(true);
        PrintSetup print = sheet.getPrintSetup();
        print.setLandscape(true);
        print.setFitWidth((short) 1);
        print.setFitHeight((short) 0);
    }

    private static void totals(Sheet sheet, int rowIndex, int labelCol, Styles st, Map<Integer, BigDecimal> sums) {
        Row row = sheet.createRow(rowIndex);
        text(row, labelCol, "Total", st.totalLabel);
        sums.forEach((col, value) -> money(row, col, value, st.totalMoney));
    }

    private static void text(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value);
        }
        cell.setCellStyle(style);
    }

    private static void money(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
        }
        cell.setCellStyle(style);
    }

    private static void whole(Row row, int col, Integer value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value);
        }
        cell.setCellStyle(style);
    }

    private static void date(Row row, int col, LocalDate value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(Date.from(value.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        cell.setCellStyle(style);
    }

    private static CellStyle statusStyle(Styles st, String status) {
        if (status == null) {
            return st.center;
        }
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "PAID", "PAID UP" -> st.paid;
            case "OVERDUE" -> st.overdue;
            case "PARTIAL" -> st.partial;
            case "DUE" -> st.due;
            default -> st.center;
        };
    }

    private static CellStyle make(Workbook wb, Font font, String format, HorizontalAlignment align,
                                  IndexedColors fill) {
        CellStyle style = wb.createCellStyle();
        if (font != null) {
            style.setFont(font);
        }
        if (format != null) {
            style.setDataFormat(wb.createDataFormat().getFormat(format));
        }
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        if (fill != null) {
            style.setFillForegroundColor(fill.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        short grey = IndexedColors.GREY_40_PERCENT.getIndex();
        style.setTopBorderColor(grey);
        style.setBottomBorderColor(grey);
        style.setLeftBorderColor(grey);
        style.setRightBorderColor(grey);
        return style;
    }

    private static final class Styles {
        final CellStyle header;
        final CellStyle text;
        final CellStyle center;
        final CellStyle date;
        final CellStyle month;
        final CellStyle money;
        final CellStyle whole;
        final CellStyle label;
        final CellStyle kvText;
        final CellStyle kvDate;
        final CellStyle kvMoney;
        final CellStyle totalLabel;
        final CellStyle totalMoney;
        final CellStyle paid;
        final CellStyle partial;
        final CellStyle due;
        final CellStyle overdue;

        Styles(Workbook wb) {
            Font bold = wb.createFont();
            bold.setBold(true);
            Font white = wb.createFont();
            white.setBold(true);
            white.setColor(IndexedColors.WHITE.getIndex());

            header = make(wb, white, null, HorizontalAlignment.CENTER, IndexedColors.DARK_BLUE);
            header.setWrapText(true);
            text = make(wb, null, null, HorizontalAlignment.LEFT, null);
            center = make(wb, null, null, HorizontalAlignment.CENTER, null);
            date = make(wb, null, "dd-mmm-yyyy", HorizontalAlignment.CENTER, null);
            month = make(wb, null, "mmm yyyy", HorizontalAlignment.CENTER, null);
            money = make(wb, null, "#,##0.00", HorizontalAlignment.RIGHT, null);
            whole = make(wb, null, "0", HorizontalAlignment.CENTER, null);
            label = make(wb, bold, null, HorizontalAlignment.LEFT, IndexedColors.GREY_25_PERCENT);
            kvText = make(wb, null, null, HorizontalAlignment.LEFT, null);
            kvDate = make(wb, null, "dd-mmm-yyyy", HorizontalAlignment.LEFT, null);
            kvMoney = make(wb, null, "#,##0.00", HorizontalAlignment.LEFT, null);
            totalLabel = make(wb, bold, null, HorizontalAlignment.LEFT, IndexedColors.GREY_25_PERCENT);
            totalMoney = make(wb, bold, "#,##0.00", HorizontalAlignment.RIGHT, IndexedColors.GREY_25_PERCENT);
            paid = make(wb, bold, null, HorizontalAlignment.CENTER, IndexedColors.LIGHT_GREEN);
            partial = make(wb, bold, null, HorizontalAlignment.CENTER, IndexedColors.LIGHT_YELLOW);
            due = make(wb, bold, null, HorizontalAlignment.CENTER, IndexedColors.PALE_BLUE);
            overdue = make(wb, bold, null, HorizontalAlignment.CENTER, IndexedColors.ROSE);
        }
    }
}