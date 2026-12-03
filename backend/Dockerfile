# GymPro API — production image (Render / any Docker host)
# Build context: repo root's backend/ directory.

# ---- build stage ----
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# ---- runtime stage ----
FROM eclipse-temurin:25-jre
WORKDIR /app

# Non-root runtime user
RUN groupadd -r gympro && useradd -r -g gympro gympro
USER gympro

# Heap ceiling sized for 512 MB instances; override via JAVA_TOOL_OPTIONS.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"

COPY --from=build /app/target/gympro-api-*.jar app.jar

EXPOSE 8080

# Render injects PORT; Spring Boot reads server.port=${PORT:8090}.
# Liveness: TCP check on the app port (JRE image has bash but no wget/curl).
# Render's own HTTP health check hits /api/health (permitAll in SecurityConfig).
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/${PORT:-8090} && exec 3>&-' || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
