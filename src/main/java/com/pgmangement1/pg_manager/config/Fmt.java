package com.pgmangement1.pg_manager.config;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Component("fmt")
public class Fmt {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_LONG = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    public String money(Number value) {
        if (value == null) {
            return "₹0";
        }
        BigDecimal amount = new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
        boolean negative = amount.signum() < 0;
        String[] parts = amount.abs().toPlainString().split("\\.");

        String result = "₹" + group(parts[0]) + ("00".equals(parts[1]) ? "" : "." + parts[1]);
        return negative ? "-" + result : result;
    }

    public String date(LocalDate date) {
        return date == null ? "-" : date.format(DATE);
    }

    public String month(LocalDate date) {
        return date == null ? "-" : date.format(MONTH);
    }

    public String monthLong(LocalDate date) {
        return date == null ? "-" : date.format(MONTH_LONG);
    }

    public String dueIn(LocalDate dueDate) {
        if (dueDate == null) {
            return "-";
        }
        long days = ChronoUnit.DAYS.between(LocalDate.now(), dueDate);
        if (days == 0) {
            return "due today";
        }
        if (days == 1) {
            return "due tomorrow";
        }
        if (days > 1) {
            return "due in " + days + " days";
        }
        if (days == -1) {
            return "1 day overdue";
        }
        return Math.abs(days) + " days overdue";
    }

    public String whatsapp(String phone) {
        String number = normalizePhone(phone);
        return number == null ? null : "https://wa.me/" + number;
    }

    public String tel(String phone) {
        String number = normalizePhone(phone);
        return number == null ? null : "tel:+" + number;
    }

    private String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");

        if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10) {
            digits = "91" + digits;
        }
        if (digits.length() < 11 || digits.length() > 15) {
            return null;
        }
        return digits;
    }

    private String group(String digits) {
        if (digits.length() <= 3) {
            return digits;
        }
        String lastThree = digits.substring(digits.length() - 3);
        String rest = digits.substring(0, digits.length() - 3);

        StringBuilder out = new StringBuilder();
        while (rest.length() > 2) {
            out.insert(0, "," + rest.substring(rest.length() - 2));
            rest = rest.substring(0, rest.length() - 2);
        }
        out.insert(0, rest);
        return out + "," + lastThree;
    }
}