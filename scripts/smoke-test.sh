#!/usr/bin/env bash
# GymPro production API smoke test — READ-ONLY checks.
#
# Usage:
#   ./scripts/smoke-test.sh                     # prompts for token + org
#   API_BASE=http://localhost:8090 ./scripts/smoke-test.sh
#   ORG_ID=<uuid> TOKEN=<id-token> ./scripts/smoke-test.sh   # non-interactive
#
# The Firebase ID token is read with `read -s` (never echoed, never logged).
# The only non-GET call is POST /api/diet-plans/ai-generate, which generates
# a plan in memory and persists nothing.

set -u
API_BASE="${API_BASE:-https://gympro-backend-0owr.onrender.com}"
PASS=0; FAIL=0; WARN=0

ok()   { PASS=$((PASS+1)); printf '  PASS  %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf '  FAIL  %s\n' "$1"; }
warn() { WARN=$((WARN+1)); printf '  WARN  %s\n' "$1"; }

req() { # method path [extra curl args...] -> sets CODE, BODY
  local method="$1" path="$2"; shift 2
  local tmp; tmp=$(mktemp)
  CODE=$(curl -sS -o "$tmp" -w '%{http_code}' --max-time 30 -X "$method" \
      -H 'Content-Type: application/json' "$@" "$API_BASE$path" 2>/dev/null)
  BODY=$(cat "$tmp"); rm -f "$tmp"
}

echo "== GymPro API smoke test =="
echo "Target: $API_BASE"
echo

# ── 1. Public health ────────────────────────────────────────────────
req GET /api/health
[ "$CODE" = "200" ] && ok "GET /api/health -> 200" || bad "GET /api/health -> $CODE"

# ── 2. Auth rejection (no token / garbage token) ────────────────────
req GET /api/me
[ "$CODE" = "401" ] && ok "GET /api/me without token -> 401" || bad "GET /api/me without token -> $CODE"
req GET /api/me -H 'Authorization: Bearer invalid-token-smoke'
[ "$CODE" = "401" ] && ok "GET /api/me with bad token -> 401" || bad "GET /api/me with bad token -> $CODE"

# ── 3. Token ────────────────────────────────────────────────────────
TOKEN="${TOKEN:-}"
if [ -z "$TOKEN" ]; then
  printf 'Paste Firebase ID token (input hidden): '
  read -rs TOKEN; echo
fi
[ -n "$TOKEN" ] || { echo "No token provided — aborting."; exit 1; }
AUTH=(-H "Authorization: Bearer $TOKEN")

# ── 4. Identity ─────────────────────────────────────────────────────
req GET /api/me "${AUTH[@]}"
if [ "$CODE" = "200" ]; then
  ok "GET /api/me -> 200"
  echo "      user: $(echo "$BODY" | jq -r '.email // .uid // .id // "?"' 2>/dev/null)"
else
  bad "GET /api/me -> $CODE  ${BODY:0:120}"
fi

req GET /api/me/profile "${AUTH[@]}"
[ "$CODE" = "200" ] && ok "GET /api/me/profile -> 200" || warn "GET /api/me/profile -> $CODE"

req GET /api/me/memberships "${AUTH[@]}"
[ "$CODE" = "200" ] && ok "GET /api/me/memberships -> 200" || warn "GET /api/me/memberships -> $CODE"

# ── 5. Organization resolution ──────────────────────────────────────
req GET /api/organizations "${AUTH[@]}"
if [ "$CODE" != "200" ]; then
  bad "GET /api/organizations -> $CODE"
else
  ok "GET /api/organizations -> 200"
  ORG_LIST=$(echo "$BODY" | jq -r 'if type=="array" then .[] else (.organizations // .content // [])[] end | "\(.id // .organizationId // "?") \(.name // .organizationName // "")"' 2>/dev/null)
  if [ -n "${ORG_ID:-}" ]; then
    :
  elif [ -n "$ORG_LIST" ]; then
    echo "      organizations you can access:"
    echo "$ORG_LIST" | sed 's/^/        /'
    printf 'Org ID to test against [first]: '
    read -r pick
    ORG_ID=$(echo "$ORG_LIST" | awk -v p="$pick" 'NR==1 && p=="" {print $1; exit} $1==p {print $1; exit}')
    [ -z "$ORG_ID" ] && ORG_ID=$(echo "$ORG_LIST" | awk 'NR==1{print $1}')
  else
    warn "No organizations returned — org-scoped checks will be skipped"
  fi
fi

# ── 6. Org-scoped reads ─────────────────────────────────────────────
if [ -n "${ORG_ID:-}" ]; then
  echo "      testing org: $ORG_ID"
  for ep in members trainers membership-plans diet-plans payments; do
    req GET "/api/$ep" "${AUTH[@]}" -H "X-Org-Id: $ORG_ID"
    case "$CODE" in
      200) ok "GET /api/$ep (org) -> 200" ;;
      403) warn "GET /api/$ep (org) -> 403 (role lacks permission — ok if expected)" ;;
      *)   bad "GET /api/$ep (org) -> $CODE ${BODY:0:100}" ;;
    esac
  done

  # ── 7. Tenant isolation: bogus org must be rejected ──────────────
  req GET /api/members "${AUTH[@]}" -H "X-Org-Id: nonexistent-org-smoke-test"
  case "$CODE" in
    401|403) ok "GET /api/members foreign org -> $CODE (rejected)" ;;
    200)     bad "GET /api/members foreign org -> 200 (ISOLATION LEAK?)" ;;
    *)       warn "GET /api/members foreign org -> $CODE" ;;
  esac

  # ── 8. Trainer self-service (404/403 acceptable if not a trainer) ──
  req GET /api/me/trainer "${AUTH[@]}" -H "X-Org-Id: $ORG_ID"
  case "$CODE" in
    200) ok "GET /api/me/trainer -> 200 (trainer profile linked)" ;;
    404|403) ok "GET /api/me/trainer -> $CODE (not a trainer — expected for owner/member)" ;;
    *) warn "GET /api/me/trainer -> $CODE" ;;
  esac

  req GET /api/me/membership "${AUTH[@]}" -H "X-Org-Id: $ORG_ID"
  case "$CODE" in
    200|404|403) ok "GET /api/me/membership -> $CODE" ;;
    *) warn "GET /api/me/membership -> $CODE" ;;
  esac

  # ── 9. AI diet endpoint — expect 503 until GEMINI_API_KEY is set ──
  req POST /api/diet-plans/ai-generate "${AUTH[@]}" -H "X-Org-Id: $ORG_ID" \
      -d '{"age":30,"gender":"male","height":175,"weight":75,"activity_level":1.4,"goal":"fat-loss","diet_preference":"veg"}'
  case "$CODE" in
    503) ok "POST /api/diet-plans/ai-generate -> 503 (expected until GEMINI_API_KEY set)" ;;
    400) warn "POST /api/diet-plans/ai-generate -> 400 (validation rejected valid input?)" ;;
    200) warn "POST /api/diet-plans/ai-generate -> 200 (AI key already configured?)" ;;
    *)   warn "POST /api/diet-plans/ai-generate -> $CODE ${BODY:0:100}" ;;
  esac

  # ── 10. AI endpoint input validation (no org header needed to 400) ──
  req POST /api/diet-plans/ai-generate "${AUTH[@]}" -H "X-Org-Id: $ORG_ID" \
      -d '{"age":5,"gender":"male","height":175,"weight":75,"activity_level":1.4,"goal":"fat-loss","diet_preference":"veg"}'
  [ "$CODE" = "400" ] && ok "ai-generate rejects age=5 -> 400" || warn "ai-generate age=5 -> $CODE"
fi

echo
echo "== Result: $PASS passed, $FAIL failed, $WARN warnings =="
[ "$FAIL" -eq 0 ]
