package com.gympro.api.training;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GeminiServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private GeminiService service(String key) {
        return new GeminiService(key, "gemini-test", "http://localhost:1");
    }

    private PlanController controller(GeminiService gemini) {
        var orgContext = mock(com.gympro.api.auth.OrgContextService.class);
        return new PlanController(
                mock(com.gympro.api.repository.WorkoutPlanRepository.class),
                mock(com.gympro.api.repository.DietPlanRepository.class),
                mock(com.gympro.api.repository.MemberRepository.class),
                mock(com.gympro.api.repository.TrainerRepository.class),
                orgContext, gemini);
    }

    private Map<String, Object> validBody() {
        return Map.of("age", 30, "gender", "male", "height", 175, "weight", 75,
                "activity_level", 1.4, "goal", "fat-loss", "diet_preference", "veg");
    }

    @Test
    void aiGenerateRejectsOutOfRangeInput() {
        PlanController c = controller(mock(GeminiService.class));
        var bad = new java.util.HashMap<>(validBody());
        bad.put("age", 5);
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> c.aiGenerateDiet("org1", bad));
        assertEquals(400, e.getStatusCode().value());
    }

    @Test
    void aiGenerateRejectsBadEnum() {
        PlanController c = controller(mock(GeminiService.class));
        var bad = new java.util.HashMap<>(validBody());
        bad.put("goal", "world-domination");
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> c.aiGenerateDiet("org1", bad));
        assertEquals(400, e.getStatusCode().value());
    }

    @Test
    void aiGenerateReturnsNormalizedPlan() {
        GeminiService gemini = mock(GeminiService.class);
        when(gemini.generateDietPlan(any())).thenReturn(new java.util.HashMap<>(
                Map.of("calories", 2200, "macros", Map.of("protein", 35, "carbs", 40, "fats", 25),
                        "description", "d", "meals", Map.of())));
        PlanController c = controller(gemini);
        Map<String, Object> out = c.aiGenerateDiet("org1", validBody());
        assertEquals(2200, out.get("calories"));
        assertEquals("fat-loss", out.get("goals"));
        assertEquals("veg", out.get("dietPreference"));
        verify(gemini).generateDietPlan(any());
    }

    @Test
    void aiGenerateRejectsForeignMember() {
        GeminiService gemini = mock(GeminiService.class);
        var memberRepo = mock(com.gympro.api.repository.MemberRepository.class);
        var orgContext = mock(com.gympro.api.auth.OrgContextService.class);
        var c = new PlanController(
                mock(com.gympro.api.repository.WorkoutPlanRepository.class),
                mock(com.gympro.api.repository.DietPlanRepository.class),
                memberRepo,
                mock(com.gympro.api.repository.TrainerRepository.class),
                orgContext, gemini);
        when(memberRepo.findById("m-other")).thenReturn(java.util.Optional.empty());
        var body = new java.util.HashMap<>(validBody());
        body.put("member_id", "m-other");
        assertThrows(ResponseStatusException.class, () -> c.aiGenerateDiet("org1", body));
        verify(gemini, never()).generateDietPlan(any());
    }

    @Test
    void blankKeyReturns503() {
        GeminiService s = service("  ");
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> s.generateDietPlan(Map.of("age", 30)));
        assertEquals(503, e.getStatusCode().value());
    }

    @Test
    void normalizePlanBoundsAndFillsMissingSlots() throws Exception {
        JsonNode root = mapper.readTree("""
                {"calories": 99999, "macros": {"protein": 40, "carbs": 30, "fats": 30},
                 "description": "test",
                 "meals": {"breakfast": [{"name": "Poha", "calories": 300, "protein": 8, "carbs": 50, "fats": 9}],
                           "lunch": [{"name": "Rice & Dal", "calories": 450, "protein": 12, "carbs": 70, "fats": 8}]}}
                """);
        Map<String, Object> plan = GeminiService.normalizePlan(root);
        assertEquals(6000, plan.get("calories"));
        @SuppressWarnings("unchecked")
        Map<String, Object> macros = (Map<String, Object>) plan.get("macros");
        assertEquals(40, macros.get("protein"));
        @SuppressWarnings("unchecked")
        Map<String, java.util.List<?>> meals = (Map<String, java.util.List<?>>) plan.get("meals");
        assertEquals(1, meals.get("breakfast").size());
        // Missing slots get a safe fallback item, never empty arrays.
        assertEquals(1, meals.get("dinner").size());
    }

    @Test
    void normalizePlanHandlesGarbage() throws Exception {
        JsonNode root = mapper.readTree("{\"calories\": \"abc\"}");
        Map<String, Object> plan = GeminiService.normalizePlan(root);
        assertEquals(800, plan.get("calories"));
        assertNotNull(plan.get("meals"));
    }
}
