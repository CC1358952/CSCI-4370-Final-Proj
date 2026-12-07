package com.sleighlist.services;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Secret Santa: exclusions, eligibility and the name draw. */
@Service
public class SantaService {

    private final Db db;

    @Autowired
    public SantaService(Db db) {
        this.db = db;
    }

    public List<Map<String, Object>> members(int groupId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT u.u_id, u.f_name, u.l_name FROM user_group ug JOIN user u ON u.u_id = ug.u_id "
                        + "WHERE ug.g_id = ? ORDER BY u.f_name, u.l_name",
                groupId);
        for (Map<String, Object> r : rows) r.putAll(GroupService.person(r));
        return rows;
    }

    public List<Map<String, Object>> exclusions(int groupId) throws SQLException {
        return db.query(
                "SELECT e.e_id, e.note, a.f_name AS a_name, b.f_name AS b_name "
                        + "FROM exclude e "
                        + "JOIN user a ON a.u_id = e.user_a "
                        + "JOIN user b ON b.u_id = e.user_b "
                        + "WHERE e.g_id = ? ORDER BY e.e_id",
                groupId);
    }

    /** Stores an exclusion once per pair, smaller user id first. */
    public int addExclusion(int groupId, int a, int b, String note) throws SQLException {
        String clean = note == null || note.isBlank() ? null : note.trim();
        return db.update(
                "INSERT INTO exclude (g_id, user_a, user_b, note) "
                        + "SELECT ?, ?, ?, ? FROM DUAL "
                        + "WHERE EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?) "
                        + "AND EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?)",
                groupId, Math.min(a, b), Math.max(a, b), clean, groupId, a, groupId, b);
    }

    public int removeExclusion(int groupId, int exclusionId) throws SQLException {
        return db.update("DELETE FROM exclude WHERE e_id = ? AND g_id = ?", exclusionId, groupId);
    }

    /**
     * Every (giver, receiver) pair allowed in the draw: two different members
     * of the group with no exclusion between them in either direction.
     */
    public List<Map<String, Object>> eligiblePairs(int groupId) throws SQLException {
        return db.query(
                "SELECT giver.u_id AS giver, receiver.u_id AS receiver, u.f_name AS receiver_name "
                        + "FROM user_group giver "
                        + "JOIN user_group receiver ON receiver.g_id = giver.g_id AND receiver.u_id <> giver.u_id "
                        + "JOIN user u ON u.u_id = receiver.u_id "
                        + "WHERE giver.g_id = ? "
                        + "AND NOT EXISTS (SELECT 1 FROM exclude e WHERE e.g_id = giver.g_id "
                        + "  AND ((e.user_a = giver.u_id AND e.user_b = receiver.u_id) "
                        + "    OR (e.user_a = receiver.u_id AND e.user_b = giver.u_id))) "
                        + "ORDER BY giver.u_id, u.f_name",
                groupId);
    }

    /** The members a user is buying for in this group, with a link to their list. */
    public List<Map<String, Object>> matchesFor(int groupId, int userId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT u.u_id, u.f_name, u.l_name, "
                        + "(SELECT MIN(w.w_id) FROM wishlist w WHERE w.wisher = u.u_id AND w.g_id = p.g_id) AS w_id "
                        + "FROM pair p JOIN user u ON u.u_id = p.receiver "
                        + "WHERE p.g_id = ? AND p.giver = ? ORDER BY u.f_name",
                groupId, userId);
        for (Map<String, Object> r : rows) r.putAll(GroupService.person(r));
        return rows;
    }

    public int pairCount(int groupId) throws SQLException {
        return Fmt.num(db.one("SELECT COUNT(*) AS n FROM pair WHERE g_id = ?", groupId).get("n"));
    }

    /**
     * Draws names: each member gives to exactly one other member and receives
     * from exactly one, respecting exclusions. Returns false if no valid draw exists.
     */
    public boolean draw(int groupId) throws SQLException {
        List<Integer> givers = new ArrayList<>();
        for (Map<String, Object> m : members(groupId)) givers.add(Fmt.num(m.get("u_id")));
        if (givers.size() < 2) return false;

        Map<Integer, List<Integer>> options = new HashMap<>();
        for (Integer g : givers) options.put(g, new ArrayList<>());
        for (Map<String, Object> p : eligiblePairs(groupId)) {
            options.get(Fmt.num(p.get("giver"))).add(Fmt.num(p.get("receiver")));
        }

        // Most constrained givers first keeps the backtracking search small.
        givers.sort((x, y) -> options.get(x).size() - options.get(y).size());
        Map<Integer, Integer> assignment = new LinkedHashMap<>();
        if (!assign(givers, 0, options, new HashSet<>(), assignment)) return false;

        try (Connection conn = db.connection()) {
            conn.setAutoCommit(false);
            try {
                db.update(conn, "DELETE FROM pair WHERE g_id = ?", groupId);
                for (Map.Entry<Integer, Integer> e : assignment.entrySet()) {
                    db.update(conn, "INSERT INTO pair (g_id, giver, receiver) VALUES (?, ?, ?)",
                            groupId, e.getKey(), e.getValue());
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
        return true;
    }

    public int reset(int groupId) throws SQLException {
        return db.update("DELETE FROM pair WHERE g_id = ?", groupId);
    }

    private boolean assign(List<Integer> givers, int index, Map<Integer, List<Integer>> options,
            Set<Integer> taken, Map<Integer, Integer> assignment) {
        if (index == givers.size()) return true;
        Integer giver = givers.get(index);
        List<Integer> choices = new ArrayList<>(options.get(giver));
        Collections.shuffle(choices);
        for (Integer receiver : choices) {
            if (taken.contains(receiver)) continue;
            taken.add(receiver);
            assignment.put(giver, receiver);
            if (assign(givers, index + 1, options, taken, assignment)) return true;
            taken.remove(receiver);
            assignment.remove(giver);
        }
        return false;
    }
}
