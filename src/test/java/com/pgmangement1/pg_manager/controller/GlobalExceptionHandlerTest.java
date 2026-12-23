package com.pgmangement1.pg_manager.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.ModelAndView;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void businessErrorsBecomeAShortPageWithTheirMessage() {
        ModelAndView view = handler.businessError(new IllegalArgumentException("Tenant not found"));
        assertEquals("problem", view.getViewName());
        assertEquals(HttpStatus.BAD_REQUEST, view.getStatus());
        assertEquals("Tenant not found", view.getModel().get("message"));

        ModelAndView state = handler.businessError(new IllegalStateException("Room is full"));
        assertEquals("Room is full", state.getModel().get("message"));
    }
}
