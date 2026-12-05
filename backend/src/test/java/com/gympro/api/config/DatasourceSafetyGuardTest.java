package com.gympro.api.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** DatasourceSafetyGuard rule tests — no Spring context, pure URL/profile logic. */
class DatasourceSafetyGuardTest {

    private static final String PROD_URL =
            "jdbc:mysql://gateway01.ap-southeast-1.prod.aws.tidbcloud.com:4000/gympro?sslMode=VERIFY_IDENTITY";
    private static final String LOCAL_URL =
            "jdbc:mysql://localhost:3307/gympro?useSSL=false&allowPublicKeyRetrieval=true";
    private static final String IT_URL =
            "jdbc:mysql://localhost:3307/gympro_it?useSSL=false&allowPublicKeyRetrieval=true";

    @Test
    void prodUrlWithoutProductionProfileIsRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> DatasourceSafetyGuard.validateJdbcUrl(PROD_URL, false));
        assertTrue(ex.getMessage().contains("production"));
        // Must not leak credentials/host detail beyond the explanation.
        assertFalse(ex.getMessage().contains("gympro?"));
    }

    @Test
    void prodUrlWithProductionProfileIsAllowed() {
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl(PROD_URL, true));
    }

    @Test
    void localhostUrlWithoutProductionProfileIsAllowed() {
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl(LOCAL_URL, false));
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl(IT_URL, false));
    }

    @Test
    void localhostUrlWithProductionProfileIsRejected() {
        assertThrows(IllegalStateException.class,
                () -> DatasourceSafetyGuard.validateJdbcUrl(LOCAL_URL, true));
        assertThrows(IllegalStateException.class,
                () -> DatasourceSafetyGuard.validateJdbcUrl(IT_URL, true));
    }

    @Test
    void blankOrNullUrlPassesThrough() {
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl(null, false));
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl("", false));
        assertDoesNotThrow(() -> DatasourceSafetyGuard.validateJdbcUrl("  ", true));
    }

    @Test
    void loopbackVariantsRejectedInProduction() {
        assertThrows(IllegalStateException.class,
                () -> DatasourceSafetyGuard.validateJdbcUrl("jdbc:mysql://127.0.0.1:3306/gympro", true));
    }
}
