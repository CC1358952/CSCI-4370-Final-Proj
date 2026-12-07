package com.sleighlist.controllers;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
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
import com.sleighlist.services.SantaService;
import com.sleighlist.services.UserService;

/** /groups/{id}/santa: exclusions, the draw and each member's private match. */
@Controller
public class SantaController extends BaseController {

    private final SantaService santa;
    private final GroupService groups;

    @Autowired
    public SantaController(UserService userService, SantaService santa, GroupService groups) {
        super(userService);
        this.santa = santa;
        this.groups = groups;
    }

    @GetMapping("/groups/{id}/santa")
    public String page(@PathVariable("id") int id, Model model) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        List<Map<String, Object>> members = santa.members(id);
        List<Map<String, Object>> pairs = santa.eligiblePairs(id);
        for (Map<String, Object> m : members) {
            List<String> names = new ArrayList<>();
            for (Map<String, Object> p : pairs) {
                if (Fmt.num(p.get("giver")) == Fmt.num(m.get("u_id"))) names.add(p.get("receiver_name").toString());
            }
            m.put("optionCount", names.size());
            m.put("optionWord", names.size() == 1 ? "option" : "options");
            m.put("optionNames", String.join(", ", names));
            m.put("stuck", names.isEmpty());
        }
        int pairCount = santa.pairCount(id);
        model.addAttribute("group", groups.group(id));
        model.addAttribute("members", members);
        model.addAttribute("memberCount", members.size());
        model.addAttribute("exclusions", santa.exclusions(id));
        model.addAttribute("drawn", pairCount > 0);
        model.addAttribute("matches", santa.matchesFor(id, me()));
        model.addAttribute("navGroups", true);
        model.addAttribute("title", "Secret Santa");
        return "santa";
    }

    @PostMapping("/groups/{id}/santa/exclusions")
    public String addExclusion(@PathVariable("id") int id, @RequestParam("memberA") int a,
            @RequestParam("memberB") int b, @RequestParam(name = "reason", required = false) String reason,
            RedirectAttributes flash) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        if (a == b) {
            flash.addFlashAttribute("flashError", "Pick two different people.");
        } else {
            try {
                if (santa.addExclusion(id, a, b, reason) > 0) flash.addFlashAttribute("flash", "Exclusion added.");
            } catch (SQLIntegrityConstraintViolationException e) {
                flash.addFlashAttribute("flashError", "Those two are already excluded.");
            }
        }
        return "redirect:/groups/" + id + "/santa";
    }

    @PostMapping("/groups/{id}/santa/exclusions/{eid}/delete")
    public String removeExclusion(@PathVariable("id") int id, @PathVariable("eid") int eid,
            RedirectAttributes flash) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        santa.removeExclusion(id, eid);
        flash.addFlashAttribute("flash", "Exclusion removed.");
        return "redirect:/groups/" + id + "/santa";
    }

    @PostMapping("/groups/{id}/santa/draw")
    public String draw(@PathVariable("id") int id, RedirectAttributes flash) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        if (santa.draw(id)) {
            flash.addFlashAttribute("flash", "Names drawn. Everyone can now see their own match.");
        } else {
            flash.addFlashAttribute("flashError", "No draw works with these exclusions. Remove one and try again.");
        }
        return "redirect:/groups/" + id + "/santa";
    }

    @PostMapping("/groups/{id}/santa/reset")
    public String reset(@PathVariable("id") int id, RedirectAttributes flash) throws SQLException {
        if (!groups.isMember(me(), id)) throw notFound();
        santa.reset(id);
        flash.addFlashAttribute("flash", "Draw cleared. Edit exclusions, then draw again.");
        return "redirect:/groups/" + id + "/santa";
    }
}
