package com.sleighlist.services;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Gift groups: membership, invite codes and the group dashboard. */
@Service
public class GroupService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();
    private final Db db;

    @Autowired
    public GroupService(Db db) {
        this.db = db;
    }

    public boolean isMember(int userId, int groupId) throws SQLException {
        return db.one("SELECT 1 FROM user_group WHERE u_id = ? AND g_id = ?", userId, groupId) != null;
    }

    public Map<String, Object> group(int groupId) throws SQLException {
        Map<String, Object> g = db.one(
                "SELECT g_id, g_name, g_code, exchange_date, DATEDIFF(exchange_date, CURDATE()) AS days_left "
                        + "FROM giftgroup WHERE g_id = ?",
                groupId);
        if (g != null) decorate(g);
        return g;
    }

    /** The groups a user belongs to, with member counts and draw status. */
    public List<Map<String, Object>> groupsFor(int userId) throws SQLException {
        List<Map<String, Object>> groups = db.query(
                "SELECT g.g_id, g.g_name, g.g_code, g.exchange_date, "
                        + "DATEDIFF(g.exchange_date, CURDATE()) AS days_left, "
                        + "COUNT(DISTINCT everyone.u_id) AS member_count, "
                        + "(SELECT COUNT(*) FROM pair p WHERE p.g_id = g.g_id) AS pair_count "
                        + "FROM user_group mine "
                        + "JOIN giftgroup g ON g.g_id = mine.g_id "
                        + "JOIN user_group everyone ON everyone.g_id = g.g_id "
                        + "WHERE mine.u_id = ? "
                        + "GROUP BY g.g_id, g.g_name, g.g_code, g.exchange_date "
                        + "ORDER BY g.exchange_date, g.g_name",
                userId);

        List<Map<String, Object>> members = db.query(
                "SELECT ug.g_id, u.u_id, u.f_name, u.l_name FROM user_group ug "
                        + "JOIN user u ON u.u_id = ug.u_id "
                        + "WHERE ug.g_id IN (SELECT g_id FROM user_group WHERE u_id = ?) "
                        + "ORDER BY ug.g_id, u.f_name, u.l_name",
                userId);

        for (Map<String, Object> g : groups) {
            decorate(g);
            List<Map<String, Object>> avatars = new ArrayList<>();
            for (Map<String, Object> m : members) {
                if (Fmt.num(m.get("g_id")) == Fmt.num(g.get("g_id"))) avatars.add(person(m));
            }
            int total = avatars.size();
            g.put("avatars", avatars.subList(0, Math.min(6, total)));
            g.put("moreCount", total > 6 ? total - 6 : null);
            g.put("drawn", Fmt.num(g.get("pair_count")) > 0);
        }
        return groups;
    }

    /** Creates a group with a fresh invite code and adds the creator to it. */
    public int createGroup(int userId, String name, LocalDate exchangeDate) throws SQLException {
        try (Connection conn = db.connection()) {
            conn.setAutoCommit(false);
            try {
                long groupId = db.insert(conn,
                        "INSERT INTO giftgroup (g_name, g_code, exchange_date) VALUES (?, ?, ?)",
                        name.trim(), uniqueCode(), java.sql.Date.valueOf(exchangeDate));
                db.update(conn, "INSERT INTO user_group (u_id, g_id) VALUES (?, ?)", userId, groupId);
                conn.commit();
                return (int) groupId;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Joins a group by invite code. Returns the group id, or -1 if the code is unknown. */
    public int joinGroup(int userId, String code) throws SQLException {
        Map<String, Object> g = db.one("SELECT g_id FROM giftgroup WHERE g_code = ?", code.trim().toUpperCase());
        if (g == null) return -1;
        int groupId = Fmt.num(g.get("g_id"));
        db.update("INSERT IGNORE INTO user_group (u_id, g_id) VALUES (?, ?)", userId, groupId);
        return groupId;
    }

    /**
     * Leaves a group: releases the user's claims on that group's lists,
     * un-shares the user's own lists, drops their Secret Santa pairs and
     * exclusions, then removes the membership. Empty groups are deleted.
     */
    public void leaveGroup(int userId, int groupId) throws SQLException {
        try (Connection conn = db.connection()) {
            conn.setAutoCommit(false);
            try {
                db.update(conn,
                        "DELETE gf FROM gift gf JOIN item i ON i.i_id = gf.i_id "
                                + "JOIN wishlist w ON w.w_id = i.w_id WHERE gf.giver = ? AND w.g_id = ?",
                        userId, groupId);
                db.update(conn, "UPDATE wishlist SET g_id = NULL WHERE wisher = ? AND g_id = ?", userId, groupId);
                db.update(conn, "DELETE FROM pair WHERE g_id = ? AND (giver = ? OR receiver = ?)",
                        groupId, userId, userId);
                db.update(conn, "DELETE FROM exclude WHERE g_id = ? AND (user_a = ? OR user_b = ?)",
                        groupId, userId, userId);
                db.update(conn, "DELETE FROM user_group WHERE u_id = ? AND g_id = ?", userId, groupId);
                db.update(conn,
                        "DELETE FROM giftgroup WHERE g_id = ? "
                                + "AND NOT EXISTS (SELECT 1 FROM user_group WHERE g_id = ?)",
                        groupId, groupId);
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Each member of the group with their shared list size, open items and value. */
    public List<Map<String, Object>> memberSummary(int groupId, int viewerId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT u.u_id, u.f_name, u.l_name, MIN(w.w_id) AS w_id, "
                        + "COUNT(i.i_id) AS item_count, "
                        + "COUNT(i.i_id) - COUNT(gf.i_id) AS unclaimed, "
                        + "COALESCE(SUM(p.price), 0) AS list_value "
                        + "FROM user_group ug "
                        + "JOIN user u ON u.u_id = ug.u_id "
                        + "LEFT JOIN wishlist w ON w.wisher = u.u_id AND w.g_id = ug.g_id "
                        + "LEFT JOIN item i ON i.w_id = w.w_id "
                        + "LEFT JOIN product p ON p.p_id = i.p_id "
                        + "LEFT JOIN gift gf ON gf.i_id = i.i_id "
                        + "WHERE ug.g_id = ? "
                        + "GROUP BY u.u_id, u.f_name, u.l_name "
                        + "ORDER BY u.f_name, u.l_name",
                groupId);
        for (Map<String, Object> r : rows) {
            r.putAll(person(r));
            boolean isMe = Fmt.num(r.get("u_id")) == viewerId;
            r.put("isMe", isMe);
            r.put("hasList", r.get("w_id") != null);
            r.put("listValue", Fmt.money(r.get("list_value")));
            int open = Fmt.num(r.get("unclaimed"));
            r.put("allClaimed", !isMe && Fmt.num(r.get("item_count")) > 0 && open == 0);
            r.put("openCount", !isMe && open > 0 ? open : null);
        }
        return rows;
    }

    /** Categories that show up most across every list shared with the group. */
    public List<Map<String, Object>> topCategories(int groupId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT c.c_name, COUNT(*) AS n "
                        + "FROM wishlist w "
                        + "JOIN item i ON i.w_id = w.w_id "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN category c ON c.c_id = p.c_id "
                        + "WHERE w.g_id = ? "
                        + "GROUP BY c.c_id, c.c_name "
                        + "ORDER BY n DESC, c.c_name "
                        + "LIMIT 6",
                groupId);
        int max = rows.isEmpty() ? 1 : Fmt.num(rows.get(0).get("n"));
        for (Map<String, Object> r : rows) {
            r.put("pct", Math.round(100.0 * Fmt.num(r.get("n")) / max));
        }
        return rows;
    }

    public static Map<String, Object> person(Map<String, Object> row) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("u_id", row.get("u_id"));
        p.put("name", row.get("f_name") + " " + row.get("l_name"));
        p.put("firstName", row.get("f_name"));
        p.put("initials", Fmt.initials(row.get("f_name"), row.get("l_name")));
        p.put("color", Fmt.color(row.get("u_id")));
        return p;
    }

    private void decorate(Map<String, Object> g) {
        g.put("date", Fmt.date(g.get("exchange_date")));
        int days = Fmt.num(g.get("days_left"));
        g.put("when", days > 1 ? days + " days away" : days == 1 ? "tomorrow" : days == 0 ? "today" : "already passed");
    }

    private String uniqueCode() throws SQLException {
        while (true) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 9; i++) sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
            String code = sb.toString();
            if (db.one("SELECT 1 FROM giftgroup WHERE g_code = ?", code) == null) return code;
        }
    }
}
