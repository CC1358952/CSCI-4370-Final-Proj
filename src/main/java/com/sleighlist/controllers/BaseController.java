package com.sleighlist.controllers;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.sleighlist.services.UserService;

import jakarta.servlet.http.HttpServletRequest;

/** Shared helpers for the page controllers. */
abstract class BaseController {

    protected final UserService userService;

    protected BaseController(UserService userService) {
        this.userService = userService;
    }

    /** The logged-in user's id. AuthInterceptor guarantees someone is logged in. */
    protected int me() {
        return userService.getLoggedInUser().getUserId();
    }

    protected static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /** The current path and query string, used as a return address for forms. */
    protected static String here(HttpServletRequest request) {
        String q = request.getQueryString();
        return request.getRequestURI() + (q == null ? "" : "?" + q);
    }

    /** Only allow redirects to paths on this site. */
    protected static String back(String returnTo, String fallback) {
        if (returnTo != null && returnTo.startsWith("/") && !returnTo.startsWith("//")) {
            return "redirect:" + returnTo;
        }
        return "redirect:" + fallback;
    }

    protected static Integer parseIntOrNull(String s) {
        try {
            return s == null || s.isBlank() ? null : Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
