package com.sleighlist.controllers;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.sleighlist.models.User;
import com.sleighlist.services.Fmt;
import com.sleighlist.services.UserService;

/** Adds the logged-in user to every page model for the shared header. */
@ControllerAdvice
public class GlobalModel {

    private final UserService userService;

    @Autowired
    public GlobalModel(UserService userService) {
        this.userService = userService;
    }

    @ModelAttribute("me")
    public Map<String, Object> me() {
        User u = userService.getLoggedInUser();
        if (u == null) return null;
        Map<String, Object> me = new HashMap<>();
        me.put("id", u.getUserId());
        me.put("firstName", u.getFirstname());
        me.put("initials", Fmt.initials(u.getFirstname(), u.getLastname()));
        me.put("color", Fmt.color(u.getUserId()));
        return me;
    }
}
