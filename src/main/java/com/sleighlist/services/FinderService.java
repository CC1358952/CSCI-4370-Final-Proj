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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * AI gift finder. Turns a plain-English request ("my dad likes fishing,
 * around $50") into catalog filters, then runs them against the product table.
 *
 * With GEMINI_API_KEY set, Google Gemini reads the request and picks
 * categories, keywords and a price range. Without a key, or if the call fails,
 * a built-in keyword parser does the same job so the page always works.
 */
@Service
public class FinderService {

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "the", "and", "or", "for", "to", "of", "in", "on", "my", "his", "her", "their", "who",
            "is", "are", "was", "likes", "like", "loves", "love", "into", "always", "something", "gift", "gifts",
            "present", "around", "under", "about", "max", "maximum", "budget", "less", "than", "over", "with",
            "that", "this", "she", "he", "they", "them", "really", "very", "some", "any", "want", "wants",
            "dad", "mom", "father", "mother", "sister", "brother", "friend", "friends", "wife", "husband",
            "boyfriend", "girlfriend", "son", "daughter", "kid", "kids", "roommate", "roommates", "coworker",
            "boss", "grandma", "grandpa", "aunt", "uncle", "cousin", "someone", "person", "enjoys", "fan",
            "snob", "lover", "nice", "good", "cool", "fun", "new", "year", "old", "price", "dollars", "usd");

    private static final Pattern RANGE = Pattern.compile("\\$?(\\d+(?:\\.\\d+)?)\\s*(?:-|to)\\s*\\$?(\\d+(?:\\.\\d+)?)");
    private static final Pattern UNDER = Pattern.compile("(?:under|below|less than|max(?:imum)?|up to|no more than)\\s*\\$?(\\d+(?:\\.\\d+)?)");
    private static final Pattern MAX_AFTER = Pattern.compile("\\$(\\d+(?:\\.\\d+)?)\\s*(?:max|or less|tops)");
    private static final Pattern OVER = Pattern.compile("(?:over|above|at least|more than)\\s*\\$?(\\d+(?:\\.\\d+)?)");
    private static final Pattern AROUND = Pattern.compile("(?:around|about|roughly|~)\\s*\\$?(\\d+(?:\\.\\d+)?)");
    private static final Pattern DOLLAR = Pattern.compile("\\$(\\d+(?:\\.\\d+)?)");

    private final Db db;
    private final ProductService products;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String apiKey;
    private final String model;

    @Autowired
    public FinderService(Db db, ProductService products,
            @Value("${GEMINI_API_KEY:}") String apiKey,
            @Value("${GEMINI_MODEL:gemini-2.5-flash}") String model) {
        this.db = db;
        this.products = products;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
    }

    /** How the request was understood. */
    public static class Reading {
        public List<Map<String, Object>> categories = new ArrayList<>();
        public List<String> keywords = new ArrayList<>();
        public BigDecimal min;
        public BigDecimal max;
        public String source;
    }

    public Reading read(String request) throws SQLException {
        List<Map<String, Object>> categories = products.categories();
        if (!apiKey.isEmpty()) {
            try {
                return askGemini(request, categories);
            } catch (Exception e) {
                System.err.println("Gemini request failed, using the keyword parser: " + e.getMessage());
            }
        }
        return parseLocally(request, categories);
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
                + "For \"around $X\" use roughly 0.7X to 1.3X. For \"under $X\" use 0 to X.\n\n"
                + "Categories:\n" + names + "\nGift request: " + request;

        ObjectNode body = json.createObjectNode();
        ArrayNode contents = body.putArray("contents");
        contents.addObject().putArray("parts").addObject().put("text", prompt);
        body.putObject("generationConfig").put("responseMimeType", "application/json").put("temperature", 0.2);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());

        String text = json.readTree(res.body()).path("candidates").path(0).path("content").path("parts").path(0)
                .path("text").asText();
        JsonNode answer = json.readTree(text);

        Reading r = new Reading();
        r.source = "Gemini (" + model + ")";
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

    // ------------------------------------------------------ keyword parser

    Reading parseLocally(String request, List<Map<String, Object>> categories) {
        Reading r = new Reading();
        r.source = "Built-in keyword parser";
        String text = request.toLowerCase(Locale.ROOT);

        Matcher m;
        if ((m = RANGE.matcher(text)).find()) {
            r.min = new BigDecimal(m.group(1));
            r.max = new BigDecimal(m.group(2));
        } else if ((m = UNDER.matcher(text)).find() || (m = MAX_AFTER.matcher(text)).find()) {
            r.max = new BigDecimal(m.group(1));
        } else if ((m = OVER.matcher(text)).find()) {
            r.min = new BigDecimal(m.group(1));
        } else if ((m = AROUND.matcher(text)).find() || (m = DOLLAR.matcher(text)).find()) {
            BigDecimal x = new BigDecimal(m.group(1));
            r.min = x.multiply(new BigDecimal("0.7")).setScale(0, java.math.RoundingMode.DOWN);
            r.max = x.multiply(new BigDecimal("1.3")).setScale(0, java.math.RoundingMode.UP);
        }

        for (String word : text.replaceAll("\\$?\\d+(\\.\\d+)?", " ").split("[^a-z]+")) {
            if (word.length() < 3 || STOPWORDS.contains(word) || r.keywords.contains(word)) continue;
            r.keywords.add(word);
        }

        // A keyword picks a category only when it names it outright, allowing
        // plurals ("toy" matches "Toys & Games"; "fishing" does not match "Fish").
        for (String k : r.keywords) {
            String singular = singular(k);
            for (Map<String, Object> c : categories) {
                if (r.categories.size() >= 3) break;
                for (String part : c.get("c_name").toString().toLowerCase(Locale.ROOT).split("[^a-z]+")) {
                    if (part.length() >= 3 && singular(part).equals(singular) && !r.categories.contains(c)) {
                        r.categories.add(c);
                        break;
                    }
                }
            }
        }
        return r;
    }

    private static String singular(String w) {
        if (w.endsWith("ies") && w.length() > 4) return w.substring(0, w.length() - 3) + "y";
        if (w.endsWith("es") && w.length() > 4 && !w.endsWith("ses")) return w.substring(0, w.length() - 1);
        if (w.endsWith("s") && !w.endsWith("ss") && w.length() > 3) return w.substring(0, w.length() - 1);
        return w;
    }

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
