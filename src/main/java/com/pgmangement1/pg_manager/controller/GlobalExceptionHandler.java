package com.pgmangement1.pg_manager.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

/**
 * Business-rule errors that a controller did not catch itself (for example a stale link to a record that is
 * gone or belongs to another PG) show a short page instead of the raw server error page, and are logged.
 * Controllers that already catch these errors, and ExportController's own handler, are not affected.
 * Anything else is left to Spring Boot, which already logs unexpected errors with their stack trace.
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ModelAndView businessError(RuntimeException e) {
        log.warn("Request refused: {}", e.getMessage());
        ModelAndView view = new ModelAndView("problem");
        view.setStatus(HttpStatus.BAD_REQUEST);
        view.addObject("message", e.getMessage());
        return view;
    }
}
