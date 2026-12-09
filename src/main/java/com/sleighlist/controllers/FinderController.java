package com.sleighlist.controllers;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.sleighlist.services.FinderService;
import com.sleighlist.services.Fmt;
import com.sleighlist.services.ListService;
import com.sleighlist.services.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** /finder: the AI gift finder. */
@Controller
public class FinderController extends BaseController {

    private final FinderService finder;
    private final ListService lists;

    @Autowired
    public FinderController(UserService userService, FinderService finder, ListService lists) {
        super(userService);
        this.finder = finder;
        this.lists = lists;
    }

    @GetMapping("/finder")
    public String page(@RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "who", required = false) String who,
            @RequestParam(name = "likes", required = false) String likes,
            @RequestParam(name = "prefs", required = false) String prefs,
            @RequestParam(name = "budget", required = false) String budget,
            @RequestParam(name = "list", required = false) String list,
            HttpServletRequest request, HttpSession session, Model model) throws SQLException {
        Integer target = ProductController.targetList(session, list);
        who = clip(who, 80);
        likes = clip(likes, 500);
        prefs = clip(prefs, 300);
        budget = clip(budget, 10);
        model.addAttribute("who", who);
        model.addAttribute("prefs", prefs);
        model.addAttribute("budget", budget);

        // The questions build one request. An older ?q= link still works as the interests.
        if (likes.isEmpty()) likes = clip(q, 500);
        model.addAttribute("likes", likes);
        if (!likes.isEmpty()) {
            String max = budget.replaceAll("[^0-9.]", "");
            StringBuilder full = new StringBuilder();
            if (!who.isEmpty()) full.append("Shopping for: ").append(who).append('\n');
            full.append("What they like: ").append(likes).append('\n');
            if (!prefs.isEmpty()) full.append("Preferences: ").append(prefs).append('\n');
            if (!max.isEmpty()) full.append("Budget: up to $").append(max).append('\n');

            model.addAttribute("searched", true);
            try {
                FinderService.Reading r = finder.read(full.toString());
                List<Map<String, Object>> results = finder.search(r);
                List<Map<String, Object>> picks = finder.curate(full.toString(), results);
                List<Map<String, Object>> others = new java.util.ArrayList<>(results);
                others.removeAll(picks);

                model.addAttribute("reading", r);
                model.addAttribute("categories", r.categories);
                model.addAttribute("keywords", r.keywords);
                model.addAttribute("hasCategories", !r.categories.isEmpty());
                model.addAttribute("hasKeywords", !r.keywords.isEmpty());
                model.addAttribute("priceRange", priceRange(r));
                model.addAttribute("source", r.source);
                model.addAttribute("forWhom", who.isEmpty() ? "them" : who);
                model.addAttribute("picks", picks);
                model.addAttribute("hasPicks", !picks.isEmpty());
                model.addAttribute("others", others);
                model.addAttribute("hasOthers", !others.isEmpty());
                model.addAttribute("noResults", results.isEmpty());
                model.addAttribute("browseUrl", browseUrl(r));
                ProductController.addListChoices(model, lists, me(), target, results, here(request));
            } catch (FinderService.AiUnavailableException e) {
                System.err.println("AI gift finder unavailable: " + e.getMessage()
                        + (e.getCause() == null ? "" : " (" + e.getCause().getMessage() + ")"));
                model.addAttribute("aiError", true);
            }
        }
        model.addAttribute("navFinder", true);
        model.addAttribute("title", "Gift finder");
        return "finder";
    }


    private static String clip(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String priceRange(FinderService.Reading r) {
        if (r.min == null && r.max == null) return "Any price";
        if (r.min == null) return "Up to " + Fmt.money(r.max);
        if (r.max == null) return Fmt.money(r.min) + " and up";
        return Fmt.money(r.min) + " to " + Fmt.money(r.max);
    }

    private static String browseUrl(FinderService.Reading r) {
        StringBuilder sb = new StringBuilder("/products?q=");
        sb.append(java.net.URLEncoder.encode(String.join(" ", r.keywords.subList(0, Math.min(1, r.keywords.size()))),
                java.nio.charset.StandardCharsets.UTF_8));
        if (r.categories.size() == 1) sb.append("&category=").append(r.categories.get(0).get("c_id"));
        if (r.min != null) sb.append("&min=").append(r.min.toPlainString());
        if (r.max != null) sb.append("&max=").append(r.max.toPlainString());
        return sb.toString();
    }
}
