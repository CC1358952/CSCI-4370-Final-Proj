package com.sleighlist.controllers;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import com.sleighlist.services.UserService;
import jakarta.servlet.http.HttpServletRequest;

/**
 * This is the controler that handles /login URL.
 */
@Controller
@RequestMapping("/login")
public class LoginController {

    // UserService has user login and registration related functions.
    private final UserService userService;

    /**
     * See notes in AuthInterceptor.java regarding how this works 
     * through dependency injection and inversion of control.
     */
    @Autowired
    public LoginController(UserService userService) {
        this.userService = userService;
    }

    /**
     * This handles serving the login page at /login URL.
     * 
     * Note that this accepts a URL parameter called error.
     * The value to this parameter can be shown to the user as an error message.
     * See notes in HashtagSearchController.java regarding URL parameters.
     */
    @GetMapping
    public String webpage(@RequestParam(name = "error", required = false) String error) {
        // Log out if the user is already logged in.
        userService.unAuthenticate();
        return error == null ? "redirect:/login.html"
                : "redirect:/login.html?error=" + URLEncoder.encode(error, StandardCharsets.UTF_8);
    }

    /**
     * This handles the /login form submission.
     * See notes in HomeController.java regardig /createpost form submission handler.
     */
    @PostMapping
    public String login(@RequestParam("username") String username,
            @RequestParam("password") String password, HttpServletRequest request) {
        boolean isAuthenticated = false;

        try {
            isAuthenticated = userService.authenticate(username, password);
        } catch (SQLException e) {
            // Redirect back to the login page with an error message if authentication
            // fails.
            String message = URLEncoder.encode("Authentication failed. Please try again.",
                    StandardCharsets.UTF_8);
            return "redirect:/login?error=" + message;
        }

        if (isAuthenticated) {
            /* Rotate session ID to prevent session fixation while keeping @SessionScope intact.
            * request.changeSessionId();
            * Redirect to home page if authentication is successful.
            */
            return "redirect:/";
        } else {
            // Redirect back to the login page with an error message if authentication
            // fails.
            String message = URLEncoder.encode("Invalid username or password. Please try again.",
                    StandardCharsets.UTF_8);
            return "redirect:/login?error=" + message;
        }
    }

}
