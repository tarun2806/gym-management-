package com.gympro.api.model;

import jakarta.persistence.*;
import java.time.Instant;

/** Public gym-activation request — never creates users/orgs/memberships. */
@Entity
@Table(name = "onboarding_requests")
public class OnboardingRequest {

    @Id @Column(length = 36) private String id;
    @Column(name = "full_name", nullable = false, length = 120) private String fullName;
    @Column(name = "organization_name", nullable = false, length = 160) private String organizationName;
    @Column(nullable = false, length = 160) private String email;
    @Column(name = "email_normalized", nullable = false, length = 160) private String emailNormalized;
    @Column(name = "org_name_normalized", nullable = false, length = 160) private String orgNameNormalized;
    @Column(nullable = false, length = 30) private String phone;
    @Column(nullable = false, length = 120) private String city;
    @Column(name = "branch_count", nullable = false) private Integer branchCount;
    @Column(columnDefinition = "TEXT") private String message;
    @Column(name = "request_type", length = 30) private String requestType;
    @Column(nullable = false, length = 20) private String kind = "ACTIVATION";
    @Column(nullable = false, length = 30) private String status = "NEW";
    @Column(name = "internal_notes", columnDefinition = "TEXT") private String internalNotes;
    @Column(name = "assigned_admin_id", length = 36) private String assignedAdminId;
    @Column(name = "activation_key_id", length = 36) private String activationKeyId;
    @Column(name = "key_sent_at") private Instant keySentAt;
    @Column(name = "key_sent_by", length = 36) private String keySentBy;
    @Column(name = "contacted_at") private Instant contactedAt;
    @Column(name = "approved_at") private Instant approvedAt;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "converted_request_id", length = 36) private String convertedRequestId;
    @Column(name = "converted_at") private Instant convertedAt;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    public String getId() { return id; } public void setId(String v) { id = v; }
    public String getFullName() { return fullName; } public void setFullName(String v) { fullName = v; }
    public String getOrganizationName() { return organizationName; } public void setOrganizationName(String v) { organizationName = v; }
    public String getEmail() { return email; } public void setEmail(String v) { email = v; }
    public String getEmailNormalized() { return emailNormalized; } public void setEmailNormalized(String v) { emailNormalized = v; }
    public String getOrgNameNormalized() { return orgNameNormalized; } public void setOrgNameNormalized(String v) { orgNameNormalized = v; }
    public String getPhone() { return phone; } public void setPhone(String v) { phone = v; }
    public String getCity() { return city; } public void setCity(String v) { city = v; }
    public Integer getBranchCount() { return branchCount; } public void setBranchCount(Integer v) { branchCount = v; }
    public String getMessage() { return message; } public void setMessage(String v) { message = v; }
    public String getRequestType() { return requestType; } public void setRequestType(String v) { requestType = v; }
    public String getKind() { return kind; } public void setKind(String v) { kind = v; }
    public String getStatus() { return status; } public void setStatus(String v) { status = v; }
    public String getInternalNotes() { return internalNotes; } public void setInternalNotes(String v) { internalNotes = v; }
    public String getAssignedAdminId() { return assignedAdminId; } public void setAssignedAdminId(String v) { assignedAdminId = v; }
    public String getActivationKeyId() { return activationKeyId; } public void setActivationKeyId(String v) { activationKeyId = v; }
    public Instant getKeySentAt() { return keySentAt; } public void setKeySentAt(Instant v) { keySentAt = v; }
    public String getKeySentBy() { return keySentBy; } public void setKeySentBy(String v) { keySentBy = v; }
    public Instant getContactedAt() { return contactedAt; } public void setContactedAt(Instant v) { contactedAt = v; }
    public Instant getApprovedAt() { return approvedAt; } public void setApprovedAt(Instant v) { approvedAt = v; }
    public Instant getCompletedAt() { return completedAt; } public void setCompletedAt(Instant v) { completedAt = v; }
    public String getConvertedRequestId() { return convertedRequestId; } public void setConvertedRequestId(String v) { convertedRequestId = v; }
    public Instant getConvertedAt() { return convertedAt; } public void setConvertedAt(Instant v) { convertedAt = v; }
    public Instant getCreatedAt() { return createdAt; } public void setCreatedAt(Instant v) { createdAt = v; }
    public Instant getUpdatedAt() { return updatedAt; } public void setUpdatedAt(Instant v) { updatedAt = v; }
}
