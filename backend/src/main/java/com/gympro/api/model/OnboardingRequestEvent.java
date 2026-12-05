package com.gympro.api.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Audit trail for onboarding request status changes and admin actions. */
@Entity
@Table(name = "onboarding_request_events")
public class OnboardingRequestEvent {

    @Id @Column(length = 36) private String id;
    @Column(name = "request_id", nullable = false, length = 36) private String requestId;
    @Column(name = "event_type", nullable = false, length = 40) private String eventType;
    @Column(name = "previous_status", length = 30) private String previousStatus;
    @Column(name = "new_status", length = 30) private String newStatus;
    @Column(name = "actor_id", length = 36) private String actorId;
    @Column(length = 500) private String description;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    public String getId() { return id; } public void setId(String v) { id = v; }
    public String getRequestId() { return requestId; } public void setRequestId(String v) { requestId = v; }
    public String getEventType() { return eventType; } public void setEventType(String v) { eventType = v; }
    public String getPreviousStatus() { return previousStatus; } public void setPreviousStatus(String v) { previousStatus = v; }
    public String getNewStatus() { return newStatus; } public void setNewStatus(String v) { newStatus = v; }
    public String getActorId() { return actorId; } public void setActorId(String v) { actorId = v; }
    public String getDescription() { return description; } public void setDescription(String v) { description = v; }
    public Instant getCreatedAt() { return createdAt; } public void setCreatedAt(Instant v) { createdAt = v; }
}
