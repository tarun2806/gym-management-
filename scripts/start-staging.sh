#!/usr/bin/env bash
# Start the GymPro backend with the STAGING profile and ONLY backend/.env.staging.
#
# Isolation strategy (verified against spring-dotenv 4.0.0):
#  - spring-dotenv has no runtime filename override; it always loads `.env`
#    from the JVM working directory (ignoreIfMissing=true).
#  - We therefore run the packaged jar from an empty temp directory so no
#    `.env` is found, and export every variable from .env.staging explicitly.
#  - backend/.env is never sourced and cannot leak into the staging process.
#
# Usage:  scripts/start-staging.sh [--build]
#   --build   run `mvn -DskipTests package` first (default: reuse existing jar)
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND_DIR="$REPO_ROOT/backend"
ENV_FILE="$BACKEND_DIR/.env.staging"
JAR="$BACKEND_DIR/target/gympro-api-0.1.0-SNAPSHOT.jar"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "ERROR: $ENV_FILE not found" >&2
  exit 1
fi
if [[ -L "$ENV_FILE" ]]; then
  echo "ERROR: refusing to source a symlinked env file" >&2
  exit 1
fi
chmod 600 "$ENV_FILE" 2>/dev/null || true

if [[ "${1:-}" == "--build" ]]; then
  (cd "$BACKEND_DIR" && mvn -q -DskipTests package)
fi
if [[ ! -f "$JAR" ]]; then
  echo "ERROR: $JAR not found — run with --build first" >&2
  exit 1
fi

# Sanity checks on variable NAMES only (never print values).
for var in DB_URL DB_USER DB_PASSWORD FIREBASE_SERVICE_ACCOUNT_PATH \
           FIREBASE_PROJECT_ID PORT CORS_ALLOWED_ORIGINS APP_BASE_URL; do
  if ! grep -qE "^${var}=" "$ENV_FILE"; then
    echo "ERROR: $var missing from $ENV_FILE" >&2
    exit 1
  fi
done

# Export exactly the variables defined in .env.staging (ignoring comments/blank).
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

# Staging-only guards: refuse to start if staging vars point at prod resources.
if [[ "${FIREBASE_PROJECT_ID:-}" == *"gympro" && "${FIREBASE_PROJECT_ID:-}" != *"staging"* ]]; then
  echo "ERROR: FIREBASE_PROJECT_ID does not look like the staging project" >&2
  exit 1
fi
case "${DB_URL:-}" in
  *gympro_staging*) ;;
  *) echo "ERROR: DB_URL does not target gympro_staging" >&2; exit 1 ;;
esac
case "${DB_URL:-}" in
  *sslMode=VERIFY_IDENTITY*) ;;
  *) echo "ERROR: DB_URL must use sslMode=VERIFY_IDENTITY" >&2; exit 1 ;;
esac

export SPRING_PROFILES_ACTIVE=staging

# Empty working dir => spring-dotenv finds no `.env` => zero leakage.
RUN_DIR="$(mktemp -d /tmp/gympro-staging.XXXXXX)"
trap 'rm -rf "$RUN_DIR"' EXIT
cd "$RUN_DIR"

echo "Starting GymPro STAGING backend (profile=staging, port=${PORT:-8091})"
echo "Working dir: $RUN_DIR (no .env present — dotenv disabled)"
exec java -jar "$JAR"
