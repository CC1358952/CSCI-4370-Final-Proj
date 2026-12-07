package com.sleighlist.services;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** The holiday budget: what a user has claimed, totaled per recipient. */
@Service
public class BudgetService {

    private final Db db;

    @Autowired
    public BudgetService(Db db) {
        this.db = db;
    }

    public BigDecimal budget(int userId) throws SQLException {
        return Fmt.dec(db.one("SELECT budget FROM user WHERE u_id = ?", userId).get("budget"));
    }

    public int setBudget(int userId, BigDecimal amount) throws SQLException {
        return db.update("UPDATE user SET budget = ? WHERE u_id = ?", amount, userId);
    }

    /** Claimed spending per recipient, largest first. */
    public List<Map<String, Object>> totalsByRecipient(int userId) throws SQLException {
        return db.query(
                "SELECT receiver.u_id, receiver.f_name, receiver.l_name, "
                        + "SUM(p.price) AS total_price, COUNT(*) AS item_count, "
                        + "SUM(CASE WHEN gf.bought THEN p.price ELSE 0 END) AS bought_total "
                        + "FROM gift gf "
                        + "JOIN item i ON i.i_id = gf.i_id "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN wishlist w ON w.w_id = i.w_id "
                        + "JOIN user receiver ON receiver.u_id = w.wisher "
                        + "WHERE gf.giver = ? "
                        + "GROUP BY receiver.u_id, receiver.f_name, receiver.l_name "
                        + "ORDER BY total_price DESC",
                userId);
    }

    /** Every gift the user has claimed, with the recipient and group. */
    public List<Map<String, Object>> claimedGifts(int userId) throws SQLException {
        List<Map<String, Object>> rows = db.query(
                "SELECT w.wisher AS u_id, gg.g_name, i.i_id, p.p_name, p.price, gf.bought "
                        + "FROM gift gf "
                        + "JOIN item i ON i.i_id = gf.i_id "
                        + "JOIN product p ON p.p_id = i.p_id "
                        + "JOIN wishlist w ON w.w_id = i.w_id "
                        + "LEFT JOIN giftgroup gg ON gg.g_id = w.g_id "
                        + "WHERE gf.giver = ? "
                        + "ORDER BY p.price DESC",
                userId);
        for (Map<String, Object> r : rows) {
            r.put("priceText", Fmt.money(r.get("price")));
            r.put("isBought", Fmt.bool(r.get("bought")));
        }
        return rows;
    }
}
