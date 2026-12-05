package com.gympro.api.repository;

import com.gympro.api.model.OnboardingRequestEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OnboardingRequestEventRepository extends JpaRepository<OnboardingRequestEvent, String> {
    List<OnboardingRequestEvent> findByRequestIdOrderByCreatedAtAsc(String requestId);
}
