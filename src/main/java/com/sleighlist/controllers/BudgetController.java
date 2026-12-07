package com.sleighlist.controllers;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.sleighlist.services.BudgetService;
import com.sleighlist.services.Fmt;
import com.sleighlist.services.GroupService;
import com.sleighlist.services.UserService;

/** /budget: claimed gifts totaled per recipient against the user's budget. */
@Controller
public class BudgetController extends BaseController {

    private final BudgetService budgets;

    @Autowired
    public BudgetController(UserService userService, BudgetService budgets) {
        super(userService);
        this.budgets = budgets;
    }

    @GetMapping("/budget")
    public String page(Model model) throws SQLException {
        BigDecimal budget = budgets.budget(me());
        List<Map<String, Object>> totals = budgets.totalsByRecipient(me());
        List<Map<String, Object>> gifts = budgets.claimedGifts(me());

        BigDecimal spent = BigDecimal.ZERO, bought = BigDecimal.ZERO;
        int giftCount = 0;
        for (Map<String, Object> t : totals) {
            spent = spent.add(Fmt.dec(t.get("total_price")));
            bought = bought.add(Fmt.dec(t.get("bought_total")));
            giftCount += Fmt.num(t.get("item_count"));
        }
        BigDecimal scale = budget.max(spent);
        List<Map<String, Object>> recipients = new ArrayList<>();
        for (Map<String, Object> t : totals) {
            Map<String, Object> r = GroupService.person(t);
            r.put("total", Fmt.money(t.get("total_price")));
            r.put("pct", Fmt.percent(Fmt.dec(t.get("total_price")), scale));
            List<Map<String, Object>> lines = new ArrayList<>();
            for (Map<String, Object> g : gifts) {
                if (Fmt.num(g.get("u_id")) == Fmt.num(t.get("u_id"))) {
                    lines.add(g);
                    r.put("groupName", g.get("g_name"));
                }
            }
            r.put("gifts", lines);
            recipients.add(r);
        }
        BigDecimal left = budget.subtract(spent);
        model.addAttribute("budget", budget.toPlainString());
        model.addAttribute("budgetText", Fmt.money(budget));
        model.addAttribute("spent", Fmt.money(spent));
        model.addAttribute("left", Fmt.money(left.abs()));
        model.addAttribute("over", left.signum() < 0);
        model.addAttribute("boughtText", Fmt.money(bought));
        model.addAttribute("giftCount", giftCount);
        model.addAttribute("peopleCount", recipients.size());
        model.addAttribute("recipients", recipients);
        model.addAttribute("none", recipients.isEmpty());
        model.addAttribute("navBudget", true);
        model.addAttribute("title", "Holiday budget");
        return "budget";
    }

    @PostMapping("/budget")
    public String update(@RequestParam("amount") String amount, RedirectAttributes flash) throws SQLException {
        try {
            BigDecimal value = new BigDecimal(amount.trim());
            if (value.signum() < 0 || value.compareTo(new BigDecimal("99999.99")) > 0) throw new NumberFormatException();
            budgets.setBudget(me(), value);
            flash.addFlashAttribute("flash", "Budget updated.");
        } catch (NumberFormatException e) {
            flash.addFlashAttribute("flashError", "Enter a budget between $0 and $99,999.99.");
        }
        return "redirect:/budget";
    }
}
