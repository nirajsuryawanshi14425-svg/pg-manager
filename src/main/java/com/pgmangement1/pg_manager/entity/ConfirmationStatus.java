package com.pgmangement1.pg_manager.entity;

/** What the tenant answered to the welcome message. Set by the manager by hand: WhatsApp replies are not read by the app. */
public enum ConfirmationStatus {
    PENDING("Pending Confirmation"),
    INFORMATION_CORRECT("Information Correct"),
    CORRECTION_REQUIRED("Correction Required"),
    WRONG_PERSON("Wrong Person");

    private final String label;

    ConfirmationStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
