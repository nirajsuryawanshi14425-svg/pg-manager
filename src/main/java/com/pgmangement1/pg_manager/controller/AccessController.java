package com.pgmangement1.pg_manager.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class AccessController {

    @RequestMapping("/access-denied")
    public String denied() {
        return "access-denied";
    }

    @GetMapping("/no-access")
    public String noAccess() {
        return "no-access";
    }
}