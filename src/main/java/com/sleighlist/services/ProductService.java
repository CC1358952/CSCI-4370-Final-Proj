package com.sleighlist.services;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Product catalog search over the 100k-row product table. */
@Service
public class ProductService {

    public static final int PAGE_SIZE = 24;

    /** Sort keys allowed in the URL, mapped to fixed ORDER BY clauses. */
    private static final Map<String, String> SORTS = Map.of(
            "rating", "p.stars DESC, p.price ASC",
            "price-asc", "p.price ASC",
            "price-desc", "p.price DESC",
            "bestseller", "p.bestseller DESC, p.stars DESC, p.price ASC");

    private final Db db;

    @Autowired
    public ProductService(Db db) {
        this.db = db;
    }

    /** Search filters. Any field may be null to mean "no filter". */
    public static class Filter {
        public String q;
        public Integer categoryId;
        public List<Integer> categoryIds;
        public BigDecimal min;
        public BigDecimal max;
        public BigDecimal minStars;
        public boolean bestsellerOnly;
        public String sort = "rating";
    }

    public static class Page {
        public List<Map<String, Object>> rows;
        public int total;
    }

    public List<Map<String, Object>> categories() throws SQLException {
        return db.query("SELECT c_id, c_name FROM category ORDER BY c_name");
    }

    public int productCount() throws SQLException {
        return Fmt.num(db.one("SELECT COUNT(*) AS n FROM product WHERE price > 0").get("n"));
    }

    /**
     * Builds the WHERE clause from fixed SQL fragments and binds every user
     * value as a parameter. Keyword search uses the FULLTEXT index on p_name.
     */
    public Page search(Filter f, int page) throws SQLException {
        return search(f, page, PAGE_SIZE);
    }

    public Page search(Filter f, int page, int pageSize) throws SQLException {
        // Products with no listed price are unavailable on Amazon, so they are hidden.
        StringBuilder where = new StringBuilder(" WHERE p.price > 0");
        List<Object> params = new ArrayList<>();

        String boolQuery = booleanQuery(f.q);
        if (boolQuery != null) {
            where.append(" AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)");
            params.add(boolQuery);
        }
        if (f.categoryId != null) {
            where.append(" AND p.c_id = ?");
            params.add(f.categoryId);
        }
        if (f.categoryIds != null && !f.categoryIds.isEmpty()) {
            where.append(" AND p.c_id IN (").append("?,".repeat(f.categoryIds.size() - 1)).append("?)");
            params.addAll(f.categoryIds);
        }
        if (f.min != null) {
            where.append(" AND p.price >= ?");
            params.add(f.min);
        }
        if (f.max != null) {
            where.append(" AND p.price <= ?");
            params.add(f.max);
        }
        if (f.minStars != null) {
            where.append(" AND p.stars >= ?");
            params.add(f.minStars);
        }
        if (f.bestsellerOnly) {
            where.append(" AND p.bestseller = 1");
        }

        Page result = new Page();
        result.total = Fmt.num(db.one("SELECT COUNT(*) AS n FROM product p" + where, params.toArray()).get("n"));

        // Keyword searches on the default sort rank by relevance first, so titles
        // containing the exact phrase come before ones that only share the words.
        String order = SORTS.getOrDefault(f.sort, SORTS.get("rating"));
        List<Object> pageParams = new ArrayList<>();
        String relevance = "";
        if (boolQuery != null && "rating".equals(f.sort == null ? "rating" : f.sort)) {
            relevance = ", MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score";
            pageParams.add(relevanceQuery(f.q));
            order = "score DESC, " + order;
        }
        pageParams.addAll(params);
        pageParams.add(pageSize);
        pageParams.add(Math.max(0, page - 1) * pageSize);
        result.rows = decorate(db.query(
                "SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name" + relevance
                        + " FROM product p JOIN category c ON c.c_id = p.c_id"
                        + where + " ORDER BY " + order + " LIMIT ? OFFSET ?",
                pageParams.toArray()));
        return result;
    }

    /**
     * The words as optional terms plus the whole phrase in quotes, used only to
     * score matches: a title with the exact phrase scores highest.
     */
    static String relevanceQuery(String q) {
        StringBuilder sb = new StringBuilder();
        List<String> words = new ArrayList<>();
        for (String word : q.toLowerCase().split("[^a-z0-9]+")) {
            if (word.length() >= 3) {
                sb.append(word).append("* ");
                words.add(word);
            }
        }
        if (words.size() > 1) sb.append('"').append(String.join(" ", words)).append('"');
        return sb.toString().trim();
    }

    public static List<Map<String, Object>> decorate(List<Map<String, Object>> rows) {
        for (Map<String, Object> r : rows) {
            r.put("priceText", Fmt.money(r.get("price")));
            BigDecimal stars = Fmt.dec(r.get("stars"));
            r.put("starsPct", stars.multiply(BigDecimal.valueOf(20)).intValue());
            r.put("isBestseller", Fmt.bool(r.get("bestseller")));
        }
        return rows;
    }

    /**
     * Turns free text into a FULLTEXT boolean query: every word of three or
     * more letters is required, with prefix matching ("mug" also finds "mugs").
     * Returns null when nothing searchable is left.
     */
    public static String booleanQuery(String q) {
        if (q == null) return null;
        StringBuilder sb = new StringBuilder();
        for (String word : q.toLowerCase().split("[^a-z0-9]+")) {
            if (word.length() >= 3) sb.append('+').append(word).append("* ");
        }
        return sb.length() == 0 ? null : sb.toString().trim();
    }
}
