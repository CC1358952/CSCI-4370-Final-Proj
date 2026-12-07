package com.sleighlist.controllers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import com.sleighlist.services.UserService;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.sql.SQLException;

@Controller
@RequestMapping("/register")
public class RegistrationController {

    // UserService has user login and registration related functions.
    private final UserService userService;

    /**
     * See notes in AuthInterceptor.java regarding how this works 
     * through dependency injection and inversion of control.
     */
    @Autowired
    public RegistrationController(UserService userService) {
        this.userService = userService;
    }

    /**
     * This function serves the /register page.
     * See notes from LoginController.java.
     */
    @GetMapping
    public String webpage(@RequestParam(name = "error", required = false) String error) {
        return error == null ? "redirect:/register.html"
                : "redirect:/register.html?error=" + URLEncoder.encode(error, StandardCharsets.UTF_8);
    }

    /**
     * This handles user registration form submissions.
     * See notes from LoginController.java.
     */
    @PostMapping
    public String register(@RequestParam("username") String username,
            @RequestParam("password") String password,
            @RequestParam("passwordRepeat") String passwordRepeat,
            @RequestParam("firstName") String firstName,
            @RequestParam("lastName") String lastName) throws UnsupportedEncodingException {
        // Passwords should have at least 8 chars.
        if (password.length() < 8) {
            // If the password is too short redirect to the registration page
            // with an error message.
            String message = URLEncoder.encode(
                    "Passwords should have at least 8 characters.",
                    StandardCharsets.UTF_8);
            return "redirect:/register?error=" + message;
        }

        if (!password.equals(passwordRepeat)) {
            // If the password repeat does not match the password redirect to the registration page
            // with an error message.
            String message = URLEncoder.encode("Passwords do not match.", StandardCharsets.UTF_8);
            return "redirect:/register?error=" + message;
        }

        try {
            boolean registrationSuccess = userService.registerUser(username,
                    password, firstName, lastName, BigDecimal.ZERO);
            if (registrationSuccess) {
                // If the registration worked redirect to the login page.
                return "redirect:/login.html?registered";
            } else {
                // If the registration fails redirect to registration page with a message.
                String message = URLEncoder
                        .encode("Registration failed. Please try again.", "UTF-8");
                return "redirect:/register?error=" + message;
            }
        } catch (SQLException e) {
            e.printStackTrace();
            String msg = (e.getErrorCode() == 1062)
                    ? "That username is already taken."
                    : "Registration failed. Please check your inputs and try again.";
            String message = URLEncoder.encode(msg, StandardCharsets.UTF_8);
            return "redirect:/register?error=" + message;
        } catch (Exception e) {
            e.printStackTrace();
            String message = URLEncoder.encode(
                    "An unexpected error occurred. Please try again.",
                    StandardCharsets.UTF_8);
           return "redirect:/register?error=" + message;
        }
    }

}
