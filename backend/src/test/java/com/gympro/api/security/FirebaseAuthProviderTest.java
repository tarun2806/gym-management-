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
        when(env.acceptsProfiles(Profiles.of("production", "staging"))).thenReturn(true); // prod-or-staging fail-closed query
        configure("proj-x", "", "");
        // ADC lookup also fails in test env → init must throw in production.
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("token verification disabled"));
    }

    @Test
    void missingCredentials_stagingProfile_failsFast() {
        when(env.acceptsProfiles(any(Profiles.class))).thenReturn(true); // staging profile active
        configure("gympro-staging-89d71", "", "");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("token verification disabled"));
    }

    @Test
    void missingCredentials_nonProductionProfile_doesNotFailFast() {
        // Only the "production" profile fails closed; any other profile
        // (dev, demo-local) warns and disables verification instead.
        when(env.acceptsProfiles(Profiles.of("production"))).thenReturn(false);
        configure("gym-management-1d3a8", "", "");
        assertDoesNotThrow(() -> provider.init());
        assertNull(ReflectionTestUtils.getField(provider, "firebaseAuth"));
    }

    @Test
    void missingServiceAccountFile_failsWithClearError() throws Exception {
        when(env.acceptsProfiles(Profiles.of("production", "staging"))).thenReturn(true); // prod-or-staging fail-closed query
        configure("proj-x", tempDir.resolve("nope.json").toString(), "");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> provider.init());
        assertTrue(ex.getMessage().contains("does not point to a readable file"));
    }

    @Test
    void unreadableServiceAccountFile_treatedAsMissing() throws Exception {
        File f = writeJson("sa.json", "{}");
        assertTrue(f.setReadable(false));
        when(env.acceptsProfiles(Profiles.of("production", "staging"))).thenReturn(true); // prod-or-staging fail-closed query
        configure("proj-x", f.getAbsolutePath(), "");
        assertThrows(IllegalStateException.class, () -> provider.init());
    }

    @Test
    void invalidJsonCredential_rejectedBySdk() throws Exception {
        when(env.acceptsProfiles(Profiles.of("production", "staging"))).thenReturn(true); // prod-or-staging fail-closed query
        configure("proj-x", "", "{not valid json");
        assertThrows(IllegalStateException.class, () -> provider.init());
    }

    @Test
    void jsonTakesPrecedenceOverPath() throws Exception {
        // Invalid JSON is consulted first — its parse error must surface,
        // proving JSON env wins over the (valid-path) file.
        File good = writeJson("sa.json", "{}");
        when(env.acceptsProfiles(Profiles.of("production", "staging"))).thenReturn(true); // prod-or-staging fail-closed query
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
}
