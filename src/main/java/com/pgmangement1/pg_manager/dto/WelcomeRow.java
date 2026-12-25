package com.pgmangement1.pg_manager.dto;

/** One line of a tenant's welcome-message history, already formatted for the page. */
public record WelcomeRow(Long id, String versionLabel, String created, String recipient, String preparedBy,
                         String sendCode, String sendLabel, String responseLabel, String text) {
}
