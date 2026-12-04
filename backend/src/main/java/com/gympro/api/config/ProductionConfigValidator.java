package com.gympro.api.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Fail-fast validation of required production configuration. Only runs
 * when the "production" Spring profile is active — dev/test startup
 * is unaffected. Never logs secret values, only variable names.
 */
@Component
public class ProductionConfigValidator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProductionConfigValidator.class);

    private final Environment env;
    private final String firebaseProjectId;
    private final String firebaseSaPath;
    private final String firebaseSaJson;
    private final String corsOrigins;
    private final String dbUrl;

    public ProductionConfigValidator(Environment env,
                                     @Value("${firebase.project-id:}") String firebaseProjectId,
                                     @Value("${firebase.service-account-path:}") String firebaseSaPath,
                                     @Value("${firebase.service-account-json:}") String firebaseSaJson,
                                     @Value("${app.cors.allowed-origins:}") String corsOrigins,
                                     @Value("${spring.datasource.url:}") String dbUrl) {
        this.env = env;
        this.firebaseProjectId = firebaseProjectId;
        this.firebaseSaPath = firebaseSaPath;
        this.firebaseSaJson = firebaseSaJson;
        this.corsOrigins = corsOrigins;
        this.dbUrl = dbUrl;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!env.acceptsProfiles(Profiles.of("production"))) return;
        List<String> missing = new ArrayList<>();
        if (isBlank(firebaseProjectId)) missing.add("FIREBASE_PROJECT_ID");
        if (isBlank(firebaseSaPath) && isBlank(firebaseSaJson))
            missing.add("FIREBASE_SERVICE_ACCOUNT_PATH or FIREBASE_SERVICE_ACCOUNT_JSON");
        else if (!isBlank(firebaseSaPath) && isBlank(firebaseSaJson)) {
            File f = new File(firebaseSaPath);
            if (!f.isFile() || !f.canRead())
                missing.add("FIREBASE_SERVICE_ACCOUNT_PATH (not a readable file)");
        }
        if (isBlank(corsOrigins) || corsOrigins.contains("localhost"))
            missing.add("CORS_ALLOWED_ORIGINS (must be a real production origin)");
        else {
            for (String origin : corsOrigins.split(",")) {
                String o = origin.trim();
                if (o.isEmpty() || o.equals("*") || !(o.startsWith("http://") || o.startsWith("https://"))) {
                    missing.add("CORS_ALLOWED_ORIGINS (each origin must be a valid http(s) URL, no wildcards)");
                    break;
                }
            }
        }
        if (isBlank(dbUrl) || dbUrl.contains("localhost"))
            missing.add("DB_URL (must not be localhost in production)");
        if (!isBlank(dbUrl) && dbUrl.contains("jdbc:mysql")
                && (dbUrl.contains("useSSL=false") || dbUrl.contains("requireSSL=false")
                    || dbUrl.contains("verifyServerCertificate=false")
                    || dbUrl.contains("sslMode=DISABLED")))
            missing.add("DB_URL TLS (useSSL/requireSSL must not be disabled; never set verifyServerCertificate=false)");
        // Certificate + hostname verification is mandatory in production.
        if (!isBlank(dbUrl) && dbUrl.contains("jdbc:mysql") && !hasVerifiedTls(dbUrl))
            missing.add("DB_URL TLS (require sslMode=VERIFY_IDENTITY/VERIFY_CA or useSSL+verifyServerCertificate=true)");
        if (missing.isEmpty()) {
            log.info("Production configuration validated");
            return;
        }
        throw new IllegalStateException(
                "Missing/invalid production configuration: " + String.join(", ", missing));
    }

    /** True when the JDBC URL enforces certificate and hostname verification. */
    private static boolean hasVerifiedTls(String dbUrl) {
        if (dbUrl.contains("sslMode=VERIFY_IDENTITY") || dbUrl.contains("sslMode=VERIFY_CA")) {
            return true;
        }
        return (dbUrl.contains("useSSL=true") || dbUrl.contains("requireSSL=true"))
                && dbUrl.contains("verifyServerCertificate=true");
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
