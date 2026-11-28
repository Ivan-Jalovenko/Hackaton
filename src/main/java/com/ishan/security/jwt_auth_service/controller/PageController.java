package com.ishan.security.jwt_auth_service.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the single-page frontend for browser routes that have no file
 * extension, so email links such as {@code /reset-password?token=...} reach
 * the app instead of a 404.
 */
@Controller
public class PageController {

    @GetMapping("/reset-password")
    public String frontendRoutes() {
        return "forward:/index.html";
    }
}
