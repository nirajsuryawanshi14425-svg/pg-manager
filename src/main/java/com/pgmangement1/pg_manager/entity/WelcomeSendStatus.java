package com.pgmangement1.pg_manager.entity;

/**
 * The state of a prepared welcome message. Only the manager can say a message was sent: the app cannot see
 * whether WhatsApp delivered or the tenant read it.
 */
public enum WelcomeSendStatus {
    PREPARED("Prepared - not opened"),
    WHATSAPP_OPENED("WhatsApp opened - send not confirmed"),
    SENT_CONFIRMED("Sent - confirmed by manager"),
    NOT_SENT("Not sent");

    private final String label;

    WelcomeSendStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
