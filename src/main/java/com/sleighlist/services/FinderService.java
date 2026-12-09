package com.sleighlist.services;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * AI gift finder. Google Gemini reads what the user said about the person
 * ("my dad likes fishing, around $50") and turns it into catalog filters,
 * which run against the product table; then Gemini curates the top picks from
 * the matches with a short reason for each. The finder needs GEMINI_API_KEY:
 * without it, or if Gemini can't be reached, it reports an error instead of
 * guessing.
 */
@Service
public class FinderService {

    private final Db db;
    private final ProductService products;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String apiKey;
    private final String model;
    /** Models to try, in order: the configured one first, then backups for when Google is busy. */
    private final List<String> models = new ArrayList<>();
    /** The model that answered the last call (shown on the page as "Read by"). */
    private final ThreadLocal<String> answeredBy = new ThreadLocal<>();

    @Autowired
    public FinderService(Db db, ProductService products,
            @Value("${GEMINI_API_KEY:}") String apiKey,
            @Value("${GEMINI_MODEL:gemini-3.1-flash-lite}") String model) {
        this.db = db;
        this.products = products;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-3.1-flash-lite" : model.trim();
        for (String m : List.of(this.model, "gemini-3.1-flash-lite", "gemini-3.5-flash-lite", "gemini-3.5-flash")) {
            if (!models.contains(m)) models.add(m);
        }
    }

    /** How the request was understood. */
    public static class Reading {
        public List<Map<String, Object>> categories = new ArrayList<>();
        public List<String> keywords = new ArrayList<>();
        public BigDecimal min;
        public BigDecimal max;
        public String source;
    }

    /** Thrown when the AI can't be used: no key, or Gemini didn't answer. */
    public static class AiUnavailableException extends Exception {
        public AiUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public Reading read(String request) throws SQLException, AiUnavailableException {
        requireKey();
        List<Map<String, Object>> categories = products.categories();
        try {
            return askGemini(request, categories);
        } catch (Exception e) {
            throw new AiUnavailableException("Gemini couldn't read the request", e);
        }
    }

    private void requireKey() throws AiUnavailableException {
        if (apiKey.isEmpty()) throw new AiUnavailableException("GEMINI_API_KEY is not set", null);
    }

    /** Finds products for a reading: keywords + price, narrowed to the categories when that still leaves results. */
    public List<Map<String, Object>> search(Reading r) throws SQLException {
        if (r.keywords.isEmpty() && r.categories.isEmpty()) return List.of();
        List<Map<String, Object>> rows = List.of();
        if (!r.categories.isEmpty()) rows = query(r, true);
        if (rows.size() < 6 && !r.keywords.isEmpty()) {
            List<Map<String, Object>> broader = query(r, false);
            Set<Object> seen = new LinkedHashSet<>();
            List<Map<String, Object>> merged = new ArrayList<>(rows);
            for (Map<String, Object> m : rows) seen.add(m.get("p_id"));
            for (Map<String, Object> m : broader) {
                if (merged.size() >= 12) break;
                if (seen.add(m.get("p_id"))) merged.add(m);
            }
            rows = merged;
        }
        return ProductService.decorate(rows);
    }

    private List<Map<String, Object>> query(Reading r, boolean inCategories) throws SQLException {
        // Boolean mode with prefix matching: "grilling" searches grill*, so
        // "grill", "grills" and "grilling" all count. Any keyword may match.
        StringBuilder terms = new StringBuilder();
        for (String k : r.keywords) {
            for (String w : k.split("[^a-z0-9]+")) {
                if (w.length() >= 3) terms.append(stem(w)).append("* ");
            }
        }
        String words = terms.toString().trim();
        StringBuilder sql = new StringBuilder(
                "SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name");
        List<Object> params = new ArrayList<>();
        if (!words.isEmpty()) {
            sql.append(", MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score");
            params.add(words);
        } else {
            sql.append(", 0 AS score");
        }
        sql.append(" FROM product p JOIN category c ON c.c_id = p.c_id WHERE p.price > 0 AND p.price >= ? AND p.price <= ?");
        params.add(r.min == null ? BigDecimal.ZERO : r.min);
        params.add(r.max == null ? new BigDecimal("99999") : r.max);
        if (!words.isEmpty()) {
            sql.append(" AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)");
            params.add(words);
        }
        if (inCategories) {
            sql.append(" AND p.c_id IN (").append("?,".repeat(r.categories.size() - 1)).append("?)");
            for (Map<String, Object> c : r.categories) params.add(c.get("c_id"));
        }
        sql.append(" ORDER BY score DESC, p.stars DESC, p.bestseller DESC LIMIT 12");
        return db.query(sql.toString(), params.toArray());
    }

    // ------------------------------------------------------------- Gemini

    private Reading askGemini(String request, List<Map<String, Object>> categories) throws Exception {
        StringBuilder names = new StringBuilder();
        for (Map<String, Object> c : categories) names.append(c.get("c_name")).append('\n');

        String prompt = "You help people pick gifts from an Amazon product catalog.\n"
                + "Read the gift request and reply with JSON only, using this shape:\n"
                + "{\"categories\": [up to 3 names copied exactly from the list below],\n"
                + " \"keywords\": [2 to 5 short product words likely to appear in product titles],\n"
                + " \"minPrice\": number or null, \"maxPrice\": number or null}\n"
                + "For \"around $X\" use roughly 0.7X to 1.3X. For \"under $X\" use 0 to X.\n"
                + "Respect stated preferences: leave out anything they say to avoid.\n\n"
                + "Categories:\n" + names + "\nGift request: " + request;

        JsonNode answer = callGemini(prompt);

        Reading r = new Reading();
        r.source = "Gemini (" + answeredBy.get() + ")";
        for (JsonNode n : answer.path("categories")) {
            for (Map<String, Object> c : categories) {
                if (c.get("c_name").toString().equalsIgnoreCase(n.asText().trim()) && !r.categories.contains(c)) {
                    r.categories.add(c);
                }
            }
        }
        for (JsonNode n : answer.path("keywords")) {
            String k = n.asText().trim().toLowerCase(Locale.ROOT);
            if (!k.isEmpty() && !r.keywords.contains(k)) r.keywords.add(k);
        }
        if (answer.path("minPrice").isNumber()) r.min = answer.path("minPrice").decimalValue();
        if (answer.path("maxPrice").isNumber()) r.max = answer.path("maxPrice").decimalValue();
        return r;
    }

    /**
     * Gemini curates the top picks: given the request and the products the
     * search found, it chooses up to six that fit best, in order, with a short
     * reason for each. Only products from the search can be picked.
     */
    public List<Map<String, Object>> curate(String request, List<Map<String, Object>> products)
            throws AiUnavailableException {
        requireKey();
        if (products.isEmpty()) return List.of();
        StringBuilder list = new StringBuilder();
        for (Map<String, Object> p : products) {
            list.append(p.get("p_id")).append(" | ").append(p.get("p_name")).append(" | $").append(p.get("price"))
                    .append(" | ").append(p.get("stars")).append(" stars | ").append(p.get("c_name")).append('\n');
        }
        String prompt = "You are a thoughtful gift curator. Here is what someone told you about the person "
                + "they're shopping for, and the products our catalog search found.\n"
                + "Pick the 3 to 6 products that fit this person best, best first. Respect their preferences "
                + "and budget, prefer well-rated items, and skip anything that doesn't really fit.\n"
                + "Reply with JSON only, using this shape:\n"
                + "{\"picks\": [{\"id\": \"product id copied exactly from the list\", "
                + "\"reason\": \"one short, warm sentence (under 20 words) on why it suits them\"}]}\n\n"
                + "What they told you:\n" + request + "\n\nProducts (id | name | price | rating | category):\n" + list;
        try {
            JsonNode answer = callGemini(prompt);
            Map<String, Map<String, Object>> byId = new java.util.HashMap<>();
            for (Map<String, Object> p : products) byId.put(p.get("p_id").toString(), p);
            List<Map<String, Object>> picks = new ArrayList<>();
            for (JsonNode n : answer.path("picks")) {
                Map<String, Object> p = byId.remove(n.path("id").asText().trim());
                if (p == null) continue;
                String reason = n.path("reason").asText("").trim();
                if (!reason.isEmpty()) p.put("reason", reason);
                picks.add(p);
                if (picks.size() == 6) break;
            }
            return picks;
        } catch (Exception e) {
            throw new AiUnavailableException("Gemini couldn't curate the picks", e);
        }
    }

    /**
     * Sends one prompt to Gemini through the Interactions API and returns the
     * JSON object in its answer. (New Gemini accounts can't use the older
     * generateContent endpoint.) Google sometimes answers "busy" (HTTP 503) or
     * takes too long, so each model in the list gets a turn before giving up.
     */
    private JsonNode callGemini(String prompt) throws Exception {
        Exception last = null;
        for (String m : models) {
            try {
                JsonNode answer = callModel(m, prompt);
                answeredBy.set(m);
                return answer;
            } catch (java.net.http.HttpTimeoutException | BusyException e) {
                last = e;
                System.err.println("Gemini " + m + " busy or slow (" + e.getMessage() + "), trying the next model");
            }
        }
        throw last;
    }

    /** Google is busy or rate-limiting: worth trying another model. */
    private static class BusyException extends Exception {
        BusyException(String message) {
            super(message);
        }
    }

    private JsonNode callModel(String m, String prompt) throws Exception {
        ObjectNode body = json.createObjectNode();
        body.put("model", m);
        body.put("input", prompt);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        int status = res.statusCode();
        if (status == 429 || status == 500 || status == 503 || status == 504) throw new BusyException("HTTP " + status);
        if (status != 200) throw new IllegalStateException("HTTP " + status);

        StringBuilder text = new StringBuilder();
        for (JsonNode step : json.readTree(res.body()).path("steps")) {
            if (!"model_output".equals(step.path("type").asText())) continue;
            for (JsonNode part : step.path("content")) {
                if ("text".equals(part.path("type").asText())) text.append(part.path("text").asText());
            }
        }
        // The answer is asked for as JSON; take the object even if it comes in a code fence.
        int start = text.indexOf("{"), end = text.lastIndexOf("}");
        if (start < 0 || end < start) throw new BusyException("no JSON in the answer");
        return json.readTree(text.substring(start, end + 1));
    }

    /** Trims common endings so "grilling" also finds "grill" and "grills". */
    private static String stem(String w) {
        if (w.endsWith("ies") && w.length() > 4) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("ing") && w.length() > 5) return w.substring(0, w.length() - 3);
        if (w.endsWith("es") && w.length() > 4) return w.substring(0, w.length() - 2);
        if (w.endsWith("s") && w.length() > 3) return w.substring(0, w.length() - 1);
        return w;
    }

    public boolean usesGemini() {
        return !apiKey.isEmpty();
    }
}
