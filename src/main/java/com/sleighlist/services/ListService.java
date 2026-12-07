package com.sleighlist.services;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Wish lists, their items, and claims ("I'm buying this") on other people's items. */
@Service
public class ListService {

    private final Db db;

    @Autowired
    public ListService(Db db) {
        this.db = db;
    }

    // ------------------------------------------------------------ own lists

    public List<Map<String, Object>> listsFor(int userId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT w.w_id, w.w_name, w.g_id, g.g_name, COUNT(i.i_id) AS item_count, "
                        + "COALESCE(SUM(p.price), 0) AS total "
                        + "FROM wishlist w "
                        + "LEFT JOIN giftgroup g ON g.g_id = w.g_id "
                        + "LEFT JOIN item i ON i.w_id = w.w_id "
                        + "LEFT JOIN product p ON p.p_id = i.p_id "
                        + "WHERE w.wisher = ? "
                        + "GROUP BY w.w_id, w.w_name, w.g_id, g.g_name "
                        + "ORDER BY w.w_id",
                userId);
        for (Map<String, Object> r : rows) {
            r.put("totalText", Fmt.money(r.get("total")));
            r.put("sharedWith", r.get("g_name") == null ? "Not shared yet" : r.get("g_name"));
        }
        return rows;
    }

    /** Items on one of the user's own lists (no claim information). */
    public List<Map<String, Object>> ownItems(int listId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT i.i_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name "
                        + "FROM item i "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN category c ON c.c_id = p.c_id "
                        + "WHERE i.w_id = ? "
                        + "ORDER BY i.priority DESC, i.i_id",
                listId);
        for (Map<String, Object> r : rows) {
            r.put("priceText", Fmt.money(r.get("price")));
            r.put("must", Fmt.num(r.get("priority")) == 1);
        }
        return rows;
    }

    public int createList(int userId, String name, Integer groupId) throws SQLException {
        try (var conn = db.connection()) {
            return (int) db.insert(conn,
                    "INSERT INTO wishlist (w_name, wisher, g_id) VALUES (?, ?, ?)", name.trim(), userId, groupId);
        }
    }

    public int shareList(int userId, int listId, Integer groupId) throws SQLException {
        return db.update("UPDATE wishlist SET g_id = ? WHERE w_id = ? AND wisher = ?", groupId, listId, userId);
    }

    public int deleteList(int userId, int listId) throws SQLException {
        return db.update("DELETE FROM wishlist WHERE w_id = ? AND wisher = ?", listId, userId);
    }

    /** Result of adding a product to a list. */
    public enum AddResult { ADDED, ALREADY_ON_LIST, NOT_YOUR_LIST }

    /** What happened when adding, plus the new item's id when it was added. */
    public record AddOutcome(AddResult result, int itemId) {}

    /**
     * Adds a product to one of the user's lists. Inserts nothing if the list
     * isn't theirs or the product is already on it.
     */
    public AddOutcome addProduct(int userId, int listId, String productId, int priority, String note)
            throws SQLException {
        String clean = note == null || note.isBlank() ? null : note.trim();
        if (clean != null && clean.length() > 255) clean = clean.substring(0, 255);
        long id;
        try (var conn = db.connection()) {
            id = db.insert(conn,
                    "INSERT INTO item (p_id, w_id, priority, note) "
                            + "SELECT ?, w.w_id, ?, ? FROM wishlist w WHERE w.w_id = ? AND w.wisher = ? "
                            + "AND NOT EXISTS (SELECT 1 FROM item i WHERE i.w_id = w.w_id AND i.p_id = ?)",
                    productId, priority, clean, listId, userId, productId);
        }
        if (id > 0) return new AddOutcome(AddResult.ADDED, (int) id);
        return new AddOutcome(listName(userId, listId) == null ? AddResult.NOT_YOUR_LIST : AddResult.ALREADY_ON_LIST, 0);
    }

    /** Item count and total value of one of the user's lists. */
    public Map<String, Object> listSummary(int userId, int listId) throws SQLException {
        Map<String, Object> row = db.one(
                "SELECT COUNT(i.i_id) AS item_count, COALESCE(SUM(p.price), 0) AS total "
                        + "FROM wishlist w "
                        + "LEFT JOIN item i ON i.w_id = w.w_id "
                        + "LEFT JOIN product p ON p.p_id = i.p_id "
                        + "WHERE w.w_id = ? AND w.wisher = ?",
                listId, userId);
        row.put("totalText", Fmt.money(row.get("total")));
        return row;
    }

    /** One item on one of the user's lists, for re-rendering its row. */
    public Map<String, Object> ownItem(int userId, int itemId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT i.i_id, i.w_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name "
                        + "FROM item i "
                        + "JOIN wishlist w ON w.w_id = i.w_id "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN category c ON c.c_id = p.c_id "
                        + "WHERE i.i_id = ? AND w.wisher = ?",
                itemId, userId);
        if (rows.isEmpty()) return null;
        Map<String, Object> r = rows.get(0);
        r.put("priceText", Fmt.money(r.get("price")));
        r.put("must", Fmt.num(r.get("priority")) == 1);
        return r;
    }

    /** The name of one of the user's lists, or null if it isn't theirs. */
    public String listName(int userId, int listId) throws SQLException {
        Map<String, Object> row = db.one("SELECT w_name FROM wishlist WHERE w_id = ? AND wisher = ?", listId, userId);
        return row == null ? null : row.get("w_name").toString();
    }

    /** Product ids already on a list, to mark them in search results. */
    public java.util.Set<String> productIdsOn(int listId) throws SQLException {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Map<String, Object> r : db.query("SELECT p_id FROM item WHERE w_id = ?", listId)) {
            ids.add(r.get("p_id").toString());
        }
        return ids;
    }

    public int updateItem(int userId, int itemId, int priority, String note) throws SQLException {
        String clean = note == null || note.isBlank() ? null : note.trim();
        if (clean != null && clean.length() > 255) clean = clean.substring(0, 255);
        return db.update(
                "UPDATE item i JOIN wishlist w ON w.w_id = i.w_id "
                        + "SET i.priority = ?, i.note = ? WHERE i.i_id = ? AND w.wisher = ?",
                priority, clean, itemId, userId);
    }

    public int deleteItem(int userId, int itemId) throws SQLException {
        return db.update(
                "DELETE i FROM item i JOIN wishlist w ON w.w_id = i.w_id WHERE i.i_id = ? AND w.wisher = ?",
                itemId, userId);
    }

    // ------------------------------------------------------- viewing a list

    public Map<String, Object> listHeader(int listId) throws SQLException {
        return db.one(
                "SELECT w.w_id, w.w_name, w.wisher, w.g_id, g.g_name, u.u_id, u.f_name, u.l_name "
                        + "FROM wishlist w "
                        + "JOIN user u ON u.u_id = w.wisher "
                        + "LEFT JOIN giftgroup g ON g.g_id = w.g_id "
                        + "WHERE w.w_id = ?",
                listId);
    }

    /** True if the viewer owns the list or shares a group with it. */
    public boolean canView(int userId, Map<String, Object> header) throws SQLException {
        if (Fmt.num(header.get("wisher")) == userId) return true;
        if (header.get("g_id") == null) return false;
        return db.one("SELECT 1 FROM user_group WHERE u_id = ? AND g_id = ?", userId, header.get("g_id")) != null;
    }

    /**
     * Items on a list with claim information. The join on the gift table only
     * matches when the viewer is not the list owner, so owners never see claims.
     */
    public List<Map<String, Object>> itemsWithClaims(int listId, int viewerId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT i.i_id, i.priority, i.note, p.p_name, p.img_url, p.p_url, p.price, c.c_name, "
                        + "gf.giver, gf.bought, u.f_name AS giver_name "
                        + "FROM item i "
                        + "JOIN wishlist w ON w.w_id = i.w_id "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN category c ON c.c_id = p.c_id "
                        + "LEFT JOIN gift gf ON gf.i_id = i.i_id AND w.wisher <> ? "
                        + "LEFT JOIN user u ON u.u_id = gf.giver "
                        + "WHERE i.w_id = ? "
                        + "ORDER BY i.priority DESC, i.i_id",
                viewerId, listId);
        for (Map<String, Object> r : rows) {
            r.put("priceText", Fmt.money(r.get("price")));
            r.put("must", Fmt.num(r.get("priority")) == 1);
            boolean claimed = r.get("giver") != null;
            boolean mine = claimed && Fmt.num(r.get("giver")) == viewerId;
            r.put("open", !claimed);
            r.put("mine", mine);
            r.put("taken", claimed && !mine);
            r.put("isBought", Fmt.bool(r.get("bought")));
        }
        return rows;
    }

    public List<Map<String, Object>> otherListsInGroup(int groupId, int listId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT w.w_id, w.w_name, u.u_id, u.f_name, u.l_name "
                        + "FROM wishlist w JOIN user u ON u.u_id = w.wisher "
                        + "WHERE w.g_id = ? AND w.w_id <> ? "
                        + "ORDER BY u.f_name, u.l_name, w.w_id",
                groupId, listId);
        for (Map<String, Object> r : rows) r.putAll(GroupService.person(r));
        return rows;
    }

    // --------------------------------------------------------------- claims

    /**
     * Claims an item for the user. Inserts nothing unless the item is on a list
     * shared with a group the user belongs to, and it isn't the user's own list.
     * The gift primary key stops an item from being claimed twice.
     */
    public int claim(int userId, int itemId) throws SQLException {
        return db.update(
                "INSERT INTO gift (i_id, giver) "
                        + "SELECT i.i_id, ? FROM item i "
                        + "JOIN wishlist w ON w.w_id = i.w_id "
                        + "JOIN user_group ug ON ug.g_id = w.g_id AND ug.u_id = ? "
                        + "WHERE i.i_id = ? AND w.wisher <> ?",
                userId, userId, itemId, userId);
    }

    public int markBought(int userId, int itemId) throws SQLException {
        return db.update("UPDATE gift SET bought = 1 WHERE i_id = ? AND giver = ?", itemId, userId);
    }

    public int unclaim(int userId, int itemId) throws SQLException {
        return db.update("DELETE FROM gift WHERE i_id = ? AND giver = ?", itemId, userId);
    }
}
