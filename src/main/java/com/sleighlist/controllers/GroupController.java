package com.sleighlist.controllers;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.sleighlist.services.Fmt;
import com.sleighlist.services.GroupService;
import com.sleighlist.services.UserService;

/** /groups (your groups) and /groups/{id} (group dashboard). */
@Controller
public class GroupController extends BaseController {

    private final GroupService groups;

    @Autowired
    public GroupController(UserService userService, GroupService groups) {
        super(userService);
        this.groups = groups;
    }

    @GetMapping("/groups")
    public String list(Model model) throws SQLException {
        List<Map<String, Object>> mine = groups.groupsFor(me());
        model.addAttribute("groups", mine);
        model.addAttribute("noGroups", mine.isEmpty());
        model.addAttribute("navGroups", true);
        model.addAttribute("title", "Your groups");
        return "groups";
    }

    @PostMapping("/groups")
    public String create(@RequestParam("name") String name, @RequestParam("exchangeDate") String date,
            RedirectAttributes flash) throws SQLException {
        LocalDate exchangeDate;
        try {
            exchangeDate = LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            flash.addFlashAttribute("flashError", "Pick an exchange date.");
            return "redirect:/groups";
        }
        if (name.trim().length() < 2 || name.trim().length() > 30) {
            flash.addFlashAttribute("flashError", "Group names need 2 to 30 characters.");
            return "redirect:/groups";
        }
        int id = groups.createGroup(me(), name, exchangeDate);
        flash.addFlashAttribute("flash", "Group created. Share the invite code so people can join.");
        return "redirect:/groups/" + id;
    }

    @PostMapping("/groups/join")
    public String join(@RequestParam("inviteCode") String code, RedirectAttributes flash) throws SQLException {
        int id = groups.joinGroup(me(), code);
        if (id < 0) {
            flash.addFlashAttribute("flashError", "No group has that invite code.");
            return "redirect:/groups";
        }
        flash.addFlashAttribute("flash", "You're in. Share a list with the group from My lists.");
        return "redirect:/groups/" + id;
    }

    @GetMapping("/groups/{id}")
    public String dashboard(@PathVariable("id") int id, Model model) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        Map<String, Object> g = groups.group(id);
        List<Map<String, Object>> members = groups.memberSummary(id, me());

        int items = 0, othersItems = 0, othersOpen = 0, lists = 0;
        BigDecimal value = BigDecimal.ZERO;
        List<Map<String, Object>> waiting = new ArrayList<>();
        for (Map<String, Object> m : members) {
            int n = Fmt.num(m.get("item_count"));
            items += n;
            if (Boolean.TRUE.equals(m.get("hasList"))) {
                lists++;
                value = value.add(Fmt.dec(m.get("list_value")));
            }
            if (!Boolean.TRUE.equals(m.get("isMe"))) {
                othersItems += n;
                othersOpen += Fmt.num(m.get("unclaimed"));
                if (m.get("openCount") != null) waiting.add(m);
            }
        }
        model.addAttribute("group", g);
        model.addAttribute("members", members);
        model.addAttribute("memberCount", members.size());
        model.addAttribute("itemCount", items);
        model.addAttribute("claimedPct", othersItems == 0 ? 0 : Math.round(100.0 * (othersItems - othersOpen) / othersItems));
        model.addAttribute("avgValue", Fmt.money(lists == 0 ? BigDecimal.ZERO
                : value.divide(BigDecimal.valueOf(lists), 2, java.math.RoundingMode.HALF_UP)));
        model.addAttribute("categories", groups.topCategories(id));
        model.addAttribute("waiting", waiting);
        model.addAttribute("navGroups", true);
        model.addAttribute("title", g.get("g_name"));
        return "group";
    }

    @PostMapping("/groups/{id}/leave")
    public String leave(@PathVariable("id") int id, RedirectAttributes flash) throws SQLException {
        if (groups.isMember(me(), id)) {
            groups.leaveGroup(me(), id);
            flash.addFlashAttribute("flash", "You left the group. Your claims there were released.");
        }
        return "redirect:/groups";
    }
}
