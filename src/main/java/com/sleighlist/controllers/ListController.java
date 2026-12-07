package com.sleighlist.controllers;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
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
import com.sleighlist.services.ListService;
import com.sleighlist.services.UserService;

/** /lists (my wish lists), /lists/{id}/view (a list as other members see it) and claims. */
@Controller
public class ListController extends BaseController {

    private final ListService lists;
    private final GroupService groups;

    @Autowired
    public ListController(UserService userService, ListService lists, GroupService groups) {
        super(userService);
        this.lists = lists;
        this.groups = groups;
    }

    @GetMapping("/lists")
    public String myLists(@RequestParam(name = "id", required = false) Integer id, Model model) throws SQLException {
        List<Map<String, Object>> mine = lists.listsFor(me());
        Map<String, Object> current = null;
        for (Map<String, Object> l : mine) {
            if (id == null ? current == null : Fmt.num(l.get("w_id")) == id) current = l;
        }
        if (current != null) {
            current.put("current", true);
            int currentGroup = current.get("g_id") == null ? -1 : Fmt.num(current.get("g_id"));
            model.addAttribute("list", current);
            model.addAttribute("items", lists.ownItems(Fmt.num(current.get("w_id"))));
            List<Map<String, Object>> shareOptions = groups.groupsFor(me());
            for (Map<String, Object> g : shareOptions) g.put("selected", Fmt.num(g.get("g_id")) == currentGroup);
            model.addAttribute("shareOptions", shareOptions);
        }
        model.addAttribute("lists", mine);
        model.addAttribute("groups", groups.groupsFor(me()));
        model.addAttribute("navLists", true);
        model.addAttribute("title", "My wish lists");
        return "lists";
    }

    @PostMapping("/lists")
    public String create(@RequestParam("name") String name,
            @RequestParam(name = "groupId", required = false) String groupId,
            RedirectAttributes flash) throws SQLException {
        Integer g = parseIntOrNull(groupId);
        if (g != null && !groups.isMember(me(), g)) g = null;
        if (name.trim().isEmpty() || name.trim().length() > 30) {
            flash.addFlashAttribute("flashError", "List names need 1 to 30 characters.");
            return "redirect:/lists";
        }
        int id = lists.createList(me(), name, g);
        flash.addFlashAttribute("flash", "List created. Add gifts from Browse or the gift finder.");
        return "redirect:/lists?id=" + id;
    }

    @PostMapping("/lists/{id}/share")
    public String share(@PathVariable("id") int id, @RequestParam(name = "groupId", required = false) String groupId,
            RedirectAttributes flash) throws SQLException {
        Integer g = parseIntOrNull(groupId);
        if (g != null && !groups.isMember(me(), g)) g = null;
        lists.shareList(me(), id, g);
        flash.addFlashAttribute("flash", g == null ? "List is private now." : "List shared with the group.");
        return "redirect:/lists?id=" + id;
    }

    @PostMapping("/lists/{id}/delete")
    public String delete(@PathVariable("id") int id, RedirectAttributes flash) throws SQLException {
        if (lists.deleteList(me(), id) > 0) flash.addFlashAttribute("flash", "List deleted.");
        return "redirect:/lists";
    }

    @PostMapping("/lists/items")
    public String addProduct(@RequestParam("productId") String productId, @RequestParam("listId") int listId,
            @RequestParam(name = "returnTo", required = false) String returnTo,
            RedirectAttributes flash) throws SQLException {
        if (lists.addProduct(me(), listId, productId, 0) > 0) {
            flash.addFlashAttribute("flash", "Added to your list.");
        } else {
            flash.addFlashAttribute("flashError", "Couldn't add that item.");
        }
        return back(returnTo, "/lists?id=" + listId);
    }

    @PostMapping("/lists/{listId}/items/{itemId}")
    public String updateItem(@PathVariable("listId") int listId, @PathVariable("itemId") int itemId,
            @RequestParam("priority") String priority, @RequestParam(name = "note", required = false) String note,
            RedirectAttributes flash) throws SQLException {
        lists.updateItem(me(), itemId, "must".equals(priority) ? 1 : 0, note);
        flash.addFlashAttribute("flash", "Saved.");
        return "redirect:/lists?id=" + listId;
    }

    @PostMapping("/lists/{listId}/items/{itemId}/delete")
    public String deleteItem(@PathVariable("listId") int listId, @PathVariable("itemId") int itemId,
            RedirectAttributes flash) throws SQLException {
        if (lists.deleteItem(me(), itemId) > 0) flash.addFlashAttribute("flash", "Removed from your list.");
        return "redirect:/lists?id=" + listId;
    }

    @GetMapping("/lists/{id}/view")
    public String view(@PathVariable("id") int id, @RequestParam(name = "preview", required = false) String preview,
            Model model) throws SQLException {
        Map<String, Object> list = lists.listHeader(id);
        if (list == null || !lists.canView(me(), list)) throw notFound();
        int owner = Fmt.num(list.get("wisher"));
        boolean isOwner = owner == me();
        boolean previewing = preview != null || isOwner;

        // Previewing renders the list exactly as the owner gets it: no claims.
        List<Map<String, Object>> items = lists.itemsWithClaims(id, previewing ? owner : me());
        int claimed = 0, mineCount = 0;
        java.math.BigDecimal mineTotal = java.math.BigDecimal.ZERO;
        for (Map<String, Object> i : items) {
            if (i.get("giver") != null) claimed++;
            if (Boolean.TRUE.equals(i.get("mine"))) {
                mineCount++;
                mineTotal = mineTotal.add(Fmt.dec(i.get("price")));
            }
        }
        list.putAll(GroupService.person(list));
        model.addAttribute("list", list);
        model.addAttribute("items", items);
        model.addAttribute("previewing", previewing);
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("itemCount", items.size());
        model.addAttribute("claimedCount", claimed);
        model.addAttribute("openCount", items.size() - claimed);
        model.addAttribute("mineCount", mineCount);
        model.addAttribute("mineTotal", Fmt.money(mineTotal));
        if (list.get("g_id") != null) {
            List<Map<String, Object>> others = lists.otherListsInGroup(Fmt.num(list.get("g_id")), id);
            model.addAttribute("others", others);
            model.addAttribute("hasOthers", !others.isEmpty());
        }
        model.addAttribute("navGroups", true);
        model.addAttribute("title", list.get("f_name") + "'s " + list.get("w_name"));
        return "friend-list";
    }

    // --------------------------------------------------------------- claims

    @PostMapping("/claims")
    public String claim(@RequestParam("itemId") int itemId,
            @RequestParam(name = "returnTo", required = false) String returnTo,
            RedirectAttributes flash) throws SQLException {
        try {
            if (lists.claim(me(), itemId) > 0) {
                flash.addFlashAttribute("flash", "Claimed. Nobody else in the group will buy it.");
            } else {
                flash.addFlashAttribute("flashError", "You can't claim that item.");
            }
        } catch (SQLIntegrityConstraintViolationException e) {
            flash.addFlashAttribute("flashError", "Someone already claimed that item.");
        }
        return back(returnTo, "/budget");
    }

    @PostMapping("/claims/{itemId}/purchased")
    public String bought(@PathVariable("itemId") int itemId,
            @RequestParam(name = "returnTo", required = false) String returnTo,
            RedirectAttributes flash) throws SQLException {
        if (lists.markBought(me(), itemId) > 0) flash.addFlashAttribute("flash", "Marked as bought.");
        return back(returnTo, "/budget");
    }

    @PostMapping("/claims/{itemId}/delete")
    public String unclaim(@PathVariable("itemId") int itemId,
            @RequestParam(name = "returnTo", required = false) String returnTo,
            RedirectAttributes flash) throws SQLException {
        if (lists.unclaim(me(), itemId) > 0) flash.addFlashAttribute("flash", "Unclaimed. It's open for others again.");
        return back(returnTo, "/budget");
    }
}
