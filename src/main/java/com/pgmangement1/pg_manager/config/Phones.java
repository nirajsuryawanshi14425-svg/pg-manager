package com.pgmangement1.pg_manager.config;


public final class Phones {
    private Phones() {
    }

    /** The 10-digit mobile number, or null if the text is not a valid 10-digit number. */
    public static String mobile10(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");

        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        return digits.length() == 10 ? digits : null;
    }

    public static String whatsapp(String phone) {
        String number = normalize(phone);
        return number == null ? null : "https://wa.me/" + number;
    }

    /** The number with country code and no symbols, for example 919876543210, or null if it is not a valid number. */
    public static String international(String phone) {
        return normalize(phone);
    }

    public static String tel(String phone) {
        String number = normalize(phone);
        return number == null ? null : "tel:+" + number;
    }

    private static String normalize(String phone) {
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
}