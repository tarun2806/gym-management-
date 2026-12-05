package com.gympro.api;

import com.gympro.api.auth.MeController;
import com.gympro.api.repository.OrganizationMembershipRepository;
import com.gympro.api.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Phase 8 — /api/health must reflect real database reachability. */
class InfrastructureReliabilityTest {

    private MeController controller(JdbcTemplate jdbc) {
        return new MeController(mock(OrganizationMembershipRepository.class),
                mock(UserRepository.class), jdbc);
    }

    @Test
    void healthOkWhenDatabaseReachable() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(eq("SELECT 1"), eq(Integer.class))).thenReturn(1);
        var res = controller(jdbc).health();
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals("ok", res.getBody().get("status"));
    }

    @Test
    void healthUnavailableWhenDatabaseDown() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class)))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("down"));
        var res = controller(jdbc).health();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, res.getStatusCode());
        assertEquals("unavailable", res.getBody().get("status"));
    }
}
