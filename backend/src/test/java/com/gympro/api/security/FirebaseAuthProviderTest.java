package com.gympro.api.security;

import com.google.firebase.FirebaseApp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for FirebaseAuthProvider credential resolution and fail-fast
 * behavior. No real service-account keys or network calls — credentials are
 * structurally invalid fixtures; the SDK rejects them before any use.
 */
class FirebaseAuthProviderTest {

    @TempDir Path tempDir;

    private Environment env;
    private FirebaseAuthProvider provider;

    @BeforeEach
    void setUp() {
        // spring-dotenv loads real .env creds into the test JVM — reset the
        // FirebaseApp singleton so each test exercises credential resolution.
        FirebaseApp.getApps().forEach(FirebaseApp::delete);
        env = mock(Environment.class);
        when(env.acceptsProfiles(anyString())).thenReturn(false); // dev profile
        provider = new FirebaseAuthProvider(env);
    }

    private void configure(String projectId, String saPath, String saJson) {
        ReflectionTestUtils.setField(provider, "projectId", projectId);
        ReflectionTestUtils.setField(provider, "serviceAccountPath", saPath);
        ReflectionTestUtils.setField(provider, "serviceAccountJson", saJson);
    }

    private File writeJson(String name, String content) throws Exception {
        Path p = tempDir.resolve(name);
        Files.writeString(p, content);
        return p.toFile();
    }

    @Test
    void missingCredentials_devProfile_warnsAndDisables() {
        configure("proj-x", "", "");
        assertDoesNotThrow(() -> provider.init());
        assertNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }

    @Test
    void missingCredentials_productionProfile_failsFast() {
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-x", "", "");
        // ADC lookup also fails in test env → init must throw in production.
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("token verification disabled"));
    }

    @Test
    void missingServiceAccountFile_failsWithClearError() throws Exception {
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-x", tempDir.resolve("nope.json").toString(), "");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("does not point to a readable file"));
    }

    @Test
    void unreadableServiceAccountFile_treatedAsMissing() throws Exception {
        File f = writeJson("sa.json", "{}");
        assertTrue(f.setReadable(false));
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-x", f.getAbsolutePath(), "");
        assertThrows(IllegalStateException.class, () -> provider.init());
    }

    @Test
    void invalidJsonCredential_rejectedBySdk() throws Exception {
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-x", "", "{not valid json");
        assertThrows(IllegalStateException.class, () -> provider.init());
    }

    @Test
    void jsonTakesPrecedenceOverPath() throws Exception {
        // Invalid JSON is consulted first — its parse error must surface,
        // proving JSON env wins over the (valid-path) file.
        File good = writeJson("sa.json", "{}");
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-x", good.getAbsolutePath(), "{bad");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertFalse(ex.getMessage().contains("readable file")); // path check never reached
    }

    @Test
    void blankValuesFallThroughToAdc() {
        configure("proj-x", "   ", "  ");
        assertDoesNotThrow(() -> provider.init()); // dev profile: ADC failure is swallowed
        assertNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }

    @Test
    void verifyRejectsNullOrBlankToken() {
        configure("proj-x", "", "");
        provider.init();
        assertNull(provider.verify(null));
        assertNull(provider.verify("   "));
    }

    @Test
    void verifyRejectsGarbageToken() {
        configure("proj-x", "", "");
        provider.init();
        assertNull(provider.verify("not.a.jwt"));
    }

    // ---------- project identity validation ----------

    /** Builds a structurally valid service-account JSON for the given project. */
    private static String serviceAccountJson(String project) throws Exception {
        var kpg = java.security.KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        var kp = kpg.generateKeyPair();
        String priv = java.util.Base64.getMimeEncoder(64, "\n".getBytes())
                .encodeToString(kp.getPrivate().getEncoded())
                .replace("\n", "\\n");
        return """
                {
                  "type": "service_account",
                  "project_id": "%s",
                  "private_key_id": "test-key-id",
                  "private_key": "-----BEGIN PRIVATE KEY-----\\n%s\\n-----END PRIVATE KEY-----\\n",
                  "client_email": "test@test.iam.gserviceaccount.com",
                  "client_id": "1234567890",
                  "auth_uri": "https://accounts.google.com/o/oauth2/auth",
                  "token_uri": "https://oauth2.googleapis.com/token",
                  "auth_provider_x509_cert_url": "https://www.googleapis.com/oauth2/v1/certs",
                  "client_x509_cert_url": "https://example.com/cert"
                }
                """.formatted(project, priv);
    }

    @Test
    void serviceAccountProjectMismatch_failsFast() throws Exception {
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("proj-expected", "", serviceAccountJson("proj-other"));
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("does not match FIREBASE_PROJECT_ID"));
    }

    @Test
    void serviceAccountProjectMismatch_devProfile_warnsAndDisables() throws Exception {
        configure("proj-expected", "", serviceAccountJson("proj-other"));
        assertDoesNotThrow(() -> provider.init()); // dev: warn + disabled, no throw
        assertNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }

    @Test
    void serviceAccountProjectMatch_initializes() throws Exception {
        configure("proj-match", "", serviceAccountJson("proj-match"));
        assertDoesNotThrow(() -> provider.init());
        assertNotNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }

    @Test
    void existingFirebaseAppProjectMismatch_failsFast() throws Exception {
        // Simulate another component having initialized Firebase for a
        // different project before this provider runs.
        FirebaseApp.initializeApp(com.google.firebase.FirebaseOptions.builder()
                .setCredentials(com.google.auth.oauth2.GoogleCredentials.fromStream(
                        new java.io.ByteArrayInputStream(
                                serviceAccountJson("app-project").getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .setProjectId("app-project")
                .build());
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(true);
        configure("different-project", "", "");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("already initialized"));
    }

    @Test
    void serviceAccountFileProjectMatch_initializes() throws Exception {
        File sa = writeJson("sa.json", serviceAccountJson("file-project"));
        configure("file-project", sa.getAbsolutePath(), "");
        assertDoesNotThrow(() -> provider.init());
        assertNotNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }
}
