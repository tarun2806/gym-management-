package com.gympro.api.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProductionConfigValidatorTest {

    @TempDir Path tempDir;

    private MockEnvironment envFor(String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return env;
    }

    private ProductionConfigValidator validator(MockEnvironment env, String projectId, String saPath,
                                                String saJson, String cors, String dbUrl) {
        return new ProductionConfigValidator(env, projectId, saPath, saJson, cors, dbUrl);
    }

    private void run(ProductionConfigValidator v) {
        v.run(new DefaultApplicationArguments());
    }

    // ---------- production ----------

    @Test
    void production_validConfig_passes() throws Exception {
        Path sa = tempDir.resolve("sa.json");
        Files.writeString(sa, "{}");
        ProductionConfigValidator v = validator(envFor("production"), "gym-management-1d3a8",
                sa.toString(), "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        assertDoesNotThrow(() -> run(v));
    }

    @Test
    void production_missingFirebaseProjectId_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "",
                "/tmp/sa.json", "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_PROJECT_ID"));
    }

    @Test
    void production_missingCredentials_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "", "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_SERVICE_ACCOUNT"));
    }

    @Test
    void production_unreadableSaPath_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/nonexistent/sa.json", "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_SERVICE_ACCOUNT_PATH"));
    }

    @Test
    void production_inlineJson_satisfiesCredentialRequirement() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "", "{\"type\":\"service_account\"}", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        assertDoesNotThrow(() -> run(v));
    }

    @Test
    void production_localhostDb_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/tmp/x", "", "https://app.example.com",
                "jdbc:mysql://localhost:3306/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("DB_URL"));
    }

    @Test
    void production_tlsDisabled_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/tmp/x", "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=DISABLED");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("TLS"));
    }

    @Test
    void production_useSslFalse_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/tmp/x", "", "https://app.example.com",
                "jdbc:mysql://db.example.com:4000/gympro?useSSL=false");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("TLS"));
    }

    @Test
    void production_localhostCors_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/tmp/x", "", "http://localhost:5173",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("CORS_ALLOWED_ORIGINS"));
    }

    @Test
    void production_blankCors_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "/tmp/x", "", "  ",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("CORS_ALLOWED_ORIGINS"));
    }

    @Test
    void production_wildcardCors_fails() {
        ProductionConfigValidator v = validator(envFor("production"), "proj",
                "", "{\"type\":\"service_account\"}", "*",
                "jdbc:mysql://db.example.com:4000/gympro?sslMode=VERIFY_IDENTITY");
        assertThrows(IllegalStateException.class, () -> run(v));
    }

    // ---------- staging ----------

    @Test
    void staging_validConfig_passes() throws Exception {
        Path sa = tempDir.resolve("sa.json");
        Files.writeString(sa, "{}");
        ProductionConfigValidator v = validator(envFor("staging"), "gympro-staging-89d71",
                sa.toString(), "", "http://localhost:5173,http://localhost:5174",
                "jdbc:mysql://gateway01.ap-southeast-1.prod.aws.tidbcloud.com:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        assertDoesNotThrow(() -> run(v));
    }

    @Test
    void staging_missingFirebaseProjectId_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "",
                "/tmp/sa.json", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_PROJECT_ID"));
    }

    @Test
    void staging_missingCredentials_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_SERVICE_ACCOUNT"));
    }

    @Test
    void staging_unreadableSaPath_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/nonexistent/sa.json", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("FIREBASE_SERVICE_ACCOUNT_PATH"));
    }

    @Test
    void staging_inlineJson_satisfiesCredentialRequirement() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "", "{\"type\":\"service_account\"}", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        assertDoesNotThrow(() -> run(v));
    }

    @Test
    void staging_localhostDb_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/tmp/x", "", "http://localhost:5173",
                "jdbc:mysql://localhost:3306/gympro_staging?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("DB_URL"));
    }

    @Test
    void staging_wrongDatabaseTarget_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/tmp/x", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("gympro_staging"));
    }

    @Test
    void staging_tlsDisabled_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/tmp/x", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=DISABLED");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("TLS"));
    }

    @Test
    void staging_missingSslMode_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/tmp/x", "", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("VERIFY_IDENTITY"));
    }

    @Test
    void staging_blankCors_fails() {
        ProductionConfigValidator v = validator(envFor("staging"), "proj",
                "/tmp/x", "", "  ",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> run(v));
        assertTrue(ex.getMessage().contains("CORS_ALLOWED_ORIGINS"));
    }

    @Test
    void staging_wildcardCors_failsButLocalhostAllowed() {
        ProductionConfigValidator bad = validator(envFor("staging"), "proj",
                "", "{\"type\":\"service_account\"}", "*",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        assertThrows(IllegalStateException.class, () -> run(bad));

        ProductionConfigValidator good = validator(envFor("staging"), "proj",
                "", "{\"type\":\"service_account\"}", "http://localhost:5173",
                "jdbc:mysql://host:4000/gympro_staging?sslMode=VERIFY_IDENTITY");
        assertDoesNotThrow(() -> run(good));
    }

    // ---------- non-production profiles skip validation ----------

    @Test
    void devProfile_noValidation() {
        ProductionConfigValidator v = validator(envFor("dev"), "",
                "", "", "", "");
        assertDoesNotThrow(() -> run(v));
    }

    @Test
    void noProfile_noValidation() {
        ProductionConfigValidator v = validator(envFor(), "",
                "", "", "", "");
        assertDoesNotThrow(() -> run(v));
    }
}
