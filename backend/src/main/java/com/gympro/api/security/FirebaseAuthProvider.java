package com.gympro.api.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;

/**
 * Verifies Firebase ID tokens via the Admin SDK.
 *
 * Credential resolution order:
 *  1. firebase.service-account-path -> service account JSON file
 *  2. Application Default Credentials
 * If none are available the provider stays disabled and all token
 * verification fails closed (requests are rejected).
 */
@Component
public class FirebaseAuthProvider {

    private static final Logger log = LoggerFactory.getLogger(FirebaseAuthProvider.class);

    @Value("${firebase.project-id:}")
    private String projectId;

    @Value("${firebase.service-account-path:}")
    private String serviceAccountPath;

    @Value("${firebase.service-account-json:}")
    private String serviceAccountJson;

    private FirebaseAuth firebaseAuth;
    private final Environment environment;

    public FirebaseAuthProvider(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void init() {
        try {
            if (!FirebaseApp.getApps().isEmpty()) {
                // An app is already initialized (e.g. by another component or a
                // previous context). Verify it belongs to the configured project
                // so credentials from a different Firebase project are never
                // accepted silently.
                String existingProject = FirebaseApp.getInstance().getOptions().getProjectId();
                if (isNotBlank(projectId) && existingProject != null
                        && !projectId.equals(existingProject)) {
                    throw new IllegalStateException(
                            "FirebaseApp already initialized for project '" + existingProject
                                    + "' but FIREBASE_PROJECT_ID is '" + projectId + "'");
                }
            } else {
                FirebaseOptions.Builder builder = FirebaseOptions.builder();
                String saJson = resolveServiceAccountJson();
                GoogleCredentials credentials;
                String saProjectId = null;
                if (saJson != null) {
                    saProjectId = extractProjectId(saJson);
                    credentials = GoogleCredentials.fromStream(new java.io.ByteArrayInputStream(
                            saJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                } else {
                    credentials = GoogleCredentials.getApplicationDefault();
                }
                // The service account must belong to the configured Firebase
                // project — credentials from a different Firebase project must
                // never be accepted silently.
                if (isNotBlank(projectId) && saProjectId != null && !projectId.equals(saProjectId)) {
                    throw new IllegalStateException(
                            "Firebase service account project_id '" + saProjectId
                                    + "' does not match FIREBASE_PROJECT_ID '" + projectId + "'");
                }
                builder.setCredentials(credentials);
                if (projectId != null && !projectId.isBlank()) {
                    builder.setProjectId(projectId);
                }
                FirebaseApp.initializeApp(builder.build());
            }
            firebaseAuth = FirebaseAuth.getInstance();
            log.info("FirebaseAuthProvider initialized (projectId={})", projectId);
        } catch (Exception e) {
            String msg = "Firebase Admin SDK not initialized — token verification disabled: " + e.getMessage();
            if (environment.acceptsProfiles(Profiles.of("production"))) {
                // Fail closed in production: auth must never run silently disabled.
                throw new IllegalStateException(msg, e);
            }
            log.warn("{}", msg);
            firebaseAuth = null;
        }
    }

    /**
     * Credential resolution order:
     *  1. firebase.service-account-json -> inline service-account JSON (env var, for containers)
     *  2. firebase.service-account-path -> service account JSON file (local dev)
     *  3. Application Default Credentials (returns null)
     */
    private String resolveServiceAccountJson() throws Exception {
        if (serviceAccountJson != null && !serviceAccountJson.isBlank()) {
            return serviceAccountJson;
        }
        if (serviceAccountPath != null && !serviceAccountPath.isBlank()) {
            File f = new File(serviceAccountPath);
            if (!f.isFile() || !f.canRead()) {
                throw new IllegalStateException(
                        "FIREBASE_SERVICE_ACCOUNT_PATH does not point to a readable file: " + serviceAccountPath);
            }
            return java.nio.file.Files.readString(f.toPath());
        }
        return null;
    }

    /** Extracts project_id from service-account JSON; null if absent/unparseable. */
    private static String extractProjectId(String saJson) {
        try {
            JsonNode node =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(saJson);
            JsonNode pid = node.get("project_id");
            return pid != null && pid.isTextual() ? pid.asText() : null;
        } catch (Exception e) {
            return null; // malformed JSON is rejected by GoogleCredentials.fromStream
        }
    }

    private static boolean isNotBlank(String s) { return s != null && !s.isBlank(); }

    /** Returns verified token claims, or null if invalid/disabled. */
    public FirebaseToken verify(String idToken) {
        if (firebaseAuth == null || idToken == null || idToken.isBlank()) {
            return null;
        }
        try {
            return firebaseAuth.verifyIdToken(idToken);
        } catch (Exception e) {
            log.debug("ID token verification failed: {}", e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static String roleClaim(FirebaseToken token) {
        Object role = token.getClaims().get("role");
        return role instanceof String s ? s : null;
    }

    public static List<?> membershipsClaim(FirebaseToken token) {
        Object m = token.getClaims().get("memberships");
        return m instanceof List<?> l ? l : List.of();
    }
}
