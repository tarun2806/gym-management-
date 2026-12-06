package com.gympro.api.training;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server-side Gemini proxy for AI diet-plan generation. The API key lives
 * only in backend configuration (GEMINI_API_KEY) — it is never exposed to
 * the browser, logged, or embedded in prompts/responses. User health inputs
 * are sent to Google as prompt content only; nothing is persisted.
 */
@Service
public class GeminiService {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String[] MEAL_SLOTS = {"breakfast", "lunch", "snacks", "dinner"};

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public GeminiService(
            @Value("${app.gemini.api-key:}") String apiKey,
            @Value("${app.gemini.model:gemini-2.0-flash}") String model,
            @Value("${app.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl) {
        this.apiKey = apiKey;
        this.model = model;
        this.baseUrl = baseUrl;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    /**
     * Generate a diet plan. {@code in} must already be validated by the
     * caller: age, gender, height, weight, activity_level, goal,
     * diet_preference. Returns a normalized plan map matching the shape the
     * frontend Nutrition Engine produces.
     */
    public Map<String, Object> generateDietPlan(Map<String, Object> in) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "AI diet generation is not configured");
        }
        String prompt = buildPrompt(in);
        String body;
        try {
            body = callGemini(prompt);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI service is temporarily unavailable");
        }
        try {
            return normalizePlan(extractJson(body));
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI returned an unusable plan — try again or use the local engine");
        }
    }

    private String callGemini(String prompt) throws Exception {
        Map<String, Object> payload = Map.of(
                "contents", new Object[]{Map.of("parts", new Object[]{Map.of("text", prompt)})},
                "generationConfig", Map.of("temperature", 0.4, "maxOutputTokens", 4096));
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/models/" + model + ":generateContent?key=" + apiKey))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            // Do not log the response body — it can echo request details.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service error");
        }
        JsonNode root = mapper.readTree(res.body());
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI returned no content");
        }
        return parts.get(0).path("text").asText("");
    }

    private String buildPrompt(Map<String, Object> in) {
        return """
                You are a sports nutritionist. Create a one-day diet plan for a gym member.
                Respond with ONLY a JSON object — no markdown, no commentary — in exactly this shape:
                {"calories": <kcal number>, "macros": {"protein": <%>, "carbs": <%>, "fats": <%>},
                 "description": "<one sentence strategy>",
                 "meals": {"breakfast": [{"name": "...", "calories": n, "protein": n, "carbs": n, "fats": n}],
                           "lunch": [same], "snacks": [same], "dinner": [same]}}
                Each meal slot must contain 1-2 items. Macros are percentage splits summing to ~100.
                Member profile: age %s, gender %s, height %scm, weight %skg, activity level %s,
                goal %s, diet preference %s. Use Indian gym-friendly foods unless the preference
                requires otherwise. Keep calories realistic for the profile (roughly 1200-4000).
                """.formatted(in.get("age"), in.get("gender"), in.get("height"), in.get("weight"),
                in.get("activity_level"), in.get("goal"), in.get("diet_preference"));
    }

    /** Strip markdown fences and parse the first JSON object in the text. */
    private JsonNode extractJson(String text) throws Exception {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            int end = t.lastIndexOf("```");
            t = (nl >= 0 ? t.substring(nl + 1) : t.substring(3));
            if (end > 0) t = t.substring(0, end);
        }
        int start = t.indexOf('{');
        int stop = t.lastIndexOf('}');
        if (start < 0 || stop <= start) throw new IllegalArgumentException("no JSON object");
        return mapper.readTree(t.substring(start, stop + 1));
    }

    /**
     * Normalize and bound-check the model output. Anything malformed becomes
     * a 502 — the frontend falls back to its local engine.
     */
    static Map<String, Object> normalizePlan(JsonNode root) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("calories", clampInt(root.path("calories"), 800, 6000));
        JsonNode macros = root.path("macros");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("protein", clampInt(macros.path("protein"), 0, 100));
        m.put("carbs", clampInt(macros.path("carbs"), 0, 100));
        m.put("fats", clampInt(macros.path("fats"), 0, 100));
        out.put("macros", m);
        out.put("description", root.path("description").asText("AI-generated nutrition plan."));
        Map<String, Object> meals = new LinkedHashMap<>();
        JsonNode mealNode = root.path("meals");
        for (String slot : MEAL_SLOTS) {
            java.util.List<Map<String, Object>> items = new java.util.ArrayList<>();
            JsonNode arr = mealNode.path(slot);
            if (arr.isArray()) {
                int i = 0;
                for (JsonNode it : arr) {
                    if (i++ >= 2) break;
                    Map<String, Object> meal = new LinkedHashMap<>();
                    meal.put("name", it.path("name").asText("Meal"));
                    meal.put("calories", clampInt(it.path("calories"), 0, 2000));
                    meal.put("protein", clampInt(it.path("protein"), 0, 300));
                    meal.put("carbs", clampInt(it.path("carbs"), 0, 400));
                    meal.put("fats", clampInt(it.path("fats"), 0, 300));
                    items.add(meal);
                }
            }
            if (items.isEmpty()) {
                Map<String, Object> fallback = new LinkedHashMap<>();
                fallback.put("name", "Balanced " + slot);
                fallback.put("calories", 0);
                fallback.put("protein", 0);
                fallback.put("carbs", 0);
                fallback.put("fats", 0);
                items.add(fallback);
            }
            meals.put(slot, items);
        }
        out.put("meals", meals);
        return out;
    }

    private static int clampInt(JsonNode n, int min, int max) {
        if (n == null || n.isMissingNode() || n.isNull()) return min;
        int v;
        if (n.isIntegralNumber()) v = n.intValue();
        else {
            try { v = Integer.parseInt(n.asText().trim()); }
            catch (NumberFormatException e) { return min; }
        }
        return Math.max(min, Math.min(max, v));
    }
}
