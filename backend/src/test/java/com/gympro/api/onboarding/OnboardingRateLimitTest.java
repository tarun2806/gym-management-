package com.gympro.api.onboarding;

import com.gympro.api.security.RateLimitFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Rate-limit policy for the public onboarding endpoint (stricter bucket). */
class OnboardingRateLimitTest {

    private RateLimitFilter filter(int max, long windowSec) {
        // onboarding overrides: 3 per 3600s; default path: 100 per 60s.
        return new RateLimitFilter(100, 60, "", max, windowSec);
    }

    private HttpServletRequest req(String method, String uri, String ip) throws Exception {
        HttpServletRequest r = mock(HttpServletRequest.class);
        when(r.getMethod()).thenReturn(method);
        when(r.getRequestURI()).thenReturn(uri);
        when(r.getRemoteAddr()).thenReturn(ip);
        return r;
    }

    private HttpServletResponse res() throws Exception {
        HttpServletResponse r = mock(HttpServletResponse.class);
        StringWriter sw = new StringWriter();
        when(r.getWriter()).thenReturn(new PrintWriter(sw));
        return r;
    }

    @Test
    void onboardingEndpointIsRateLimitedStricterThanDefault() throws Exception {
        RateLimitFilter f = filter(3, 3600);
        FilterChain chain = mock(FilterChain.class);
        String uri = "/api/onboarding-requests";

        // First 3 pass through to the chain.
        for (int i = 0; i < 3; i++) {
            f.doFilter(req("POST", uri, "1.2.3.4"), res(), chain);
        }
        verify(chain, times(3)).doFilter(any(), any());

        // 4th within the window → 429, chain not invoked again.
        HttpServletResponse blocked = res();
        f.doFilter(req("POST", uri, "1.2.3.4"), blocked, chain);
        verify(blocked).setStatus(429);
        verify(chain, times(3)).doFilter(any(), any());
    }

    @Test
    void nonPostAndOtherPathsAreNotOnboardingLimited() throws Exception {
        RateLimitFilter f = filter(1, 3600);
        FilterChain chain = mock(FilterChain.class);

        // GET on the same path is not a limited method at all.
        f.doFilter(req("GET", "/api/onboarding-requests", "1.2.3.4"), res(), chain);
        verify(chain).doFilter(any(), any());

        // A different POST path uses the lenient default bucket (100/min).
        for (int i = 0; i < 5; i++) {
            f.doFilter(req("POST", "/api/owner/validate-key", "5.6.7.8"), res(), chain);
        }
        verify(chain, times(6)).doFilter(any(), any());
    }

    @Test
    void limitsArePerClientIp() throws Exception {
        RateLimitFilter f = filter(1, 3600);
        FilterChain chain = mock(FilterChain.class);
        String uri = "/api/onboarding-requests";

        f.doFilter(req("POST", uri, "1.1.1.1"), res(), chain);
        f.doFilter(req("POST", uri, "2.2.2.2"), res(), chain); // different IP → allowed
        verify(chain, times(2)).doFilter(any(), any());

        HttpServletResponse blocked = res();
        f.doFilter(req("POST", uri, "1.1.1.1"), blocked, chain);
        verify(blocked).setStatus(429);
    }
}
