package com.gympro.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Framework-level 400s (missing required header/param) must surface the same
 * {@code {"message": ...}} shape as ResponseStatusException — otherwise clients
 * only see a bare "API 400" with no actionable detail.
 */
class GlobalExceptionHandlerTest {

    @RestController
    static class ProbeController {
        @GetMapping("/probe/header")
        String needsHeader(@RequestHeader("X-Org-Id") String orgId) {
            return "ok:" + orgId;
        }

        @GetMapping("/probe/param")
        String needsParam(@RequestParam("q") String q) {
            return "ok:" + q;
        }
    }

    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void missingRequiredHeaderReturnsMessageBody() throws Exception {
        mvc.perform(get("/probe/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("missing required header 'X-Org-Id'"));
    }

    @Test
    void missingRequiredParamReturnsMessageBody() throws Exception {
        mvc.perform(get("/probe/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("missing required parameter 'q'"));
    }

    @Test
    void presentHeaderStillWorks() throws Exception {
        mvc.perform(get("/probe/header").header("X-Org-Id", "org-1"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string("ok:org-1"));
    }
}
