package com.gympro.api.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Datasource safety guard — fails fast BEFORE any connection pool starts or
 * Flyway runs when the resolved JDBC URL is unsafe for the active profile.
 *
 * Incident this prevents: spring-dotenv loads backend/.env on every local
 * boot, so a production DB_URL silently replaced the localhost default and
 * Flyway migrated production. This guard makes that impossible:
 *
 * <ul>
 *   <li>Non-production profiles (local/dev/test/default): any TiDB Cloud host
 *       is rejected — production requires the explicit {@code production}
 *       Spring profile opt-in.</li>
 *   <li>{@code production} profile: localhost/loopback URLs are rejected —
 *       production must use the real remote datasource ( complements
 *       {@link ProductionConfigValidator}, which runs too late: Flyway
 *       migrates before ApplicationRunner validators execute).</li>
 * </ul>
 *
 * Runs in postProcessBeforeInitialization so HikariCP never opens a socket.
 * Never logs credentials or full URLs — host pattern only.
 */
@Component
public class DatasourceSafetyGuard implements BeanPostProcessor {

    /** Host substring identifying managed TiDB Cloud (production). */
    private static final String PROD_DB_HOST_MARKER = "tidbcloud.com";

    private final Environment env;

    public DatasourceSafetyGuard(Environment env) {
        this.env = env;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof HikariDataSource ds) {
            validate(ds.getJdbcUrl());
        }
        return bean;
    }

    /**
     * Core rule, extracted for direct unit testing.
     *
     * @param jdbcUrl           resolved JDBC URL (may be null/blank)
     * @param productionProfile whether the "production" profile is active
     */
    static void validateJdbcUrl(String jdbcUrl, boolean productionProfile) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            // No URL resolved — let Spring's own missing-datasource failure
            // surface rather than masking it here.
            return;
        }
        String lower = jdbcUrl.toLowerCase();
        boolean prodHost = lower.contains(PROD_DB_HOST_MARKER);
        boolean localHost = lower.contains("localhost") || lower.contains("127.0.0.1")
                || lower.contains("::1");

        if (prodHost && !productionProfile) {
            throw new IllegalStateException(
                    "Unsafe datasource: JDBC URL points at a TiDB Cloud host but the "
                    + "'production' Spring profile is NOT active. This looks like a "
                    + "production database reached from a local/test run (backend/.env "
                    + "may be supplying DB_URL). Aborting before any connection or "
                    + "migration. To run locally, set DB_URL to the local database "
                    + "(jdbc:mysql://localhost:3307/gympro...) or remove it from .env. "
                    + "Production deploys must set SPRING_PROFILES_ACTIVE=production.");
        }
        if (productionProfile && localHost) {
            throw new IllegalStateException(
                    "Unsafe datasource: 'production' profile is active but the JDBC URL "
                    + "points at localhost. Production must use the remote datasource.");
        }
    }

    private void validate(String jdbcUrl) {
        validateJdbcUrl(jdbcUrl, env.acceptsProfiles(Profiles.of("production")));
    }
}
