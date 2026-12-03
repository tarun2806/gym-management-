# Known Issues & Remediation — Phase 6

## Outstanding issues (prioritized)

### HIGH — none blocking release

### MEDIUM

| # | Issue | Impact | Remediation | Owner action? |
|---|---|---|---|---|
| 1 | npm dev-dep vulnerabilities (websocket-driver critical, grpc-js high ×4) | Dev-only; not shipped | `npm audit fix` (safe); defer firebase major bump | No — I can run fix |
| 2 | `firebase@12.19.0` vs rules-unit-testing ^13 mismatch | Dev/test warning only | Bump rules-unit-testing or align firebase version in devDeps | No |
| 3 | Empty prod subscription plans | Subscriptions unusable until seeded | Owner approves plan config → create via platform admin API | **Yes — decision** |
| 4 | Razorpay dormant | No online payments | Owner provides test keys → configure Render env | **Yes — keys+approval** |
| 5 | SMTP unset | Invite/expiry emails don't send | Owner provides SMTP creds → Render env | **Yes — creds** |
| 6 | Render free cold starts ~25–60s | First-hit UX | Upgrade to paid Render or accept for demo | **Yes — cost decision** |
| 7 | `/api/notifications` unused by frontend | Dead endpoint | Wire into Notifications page or remove | Minor decision |
| 8 | No backup runbook executed | Data-loss risk if TiDB fails | Approve mysqldump schedule to object storage | **Yes — approval** |

### LOW

| # | Issue | Note |
|---|---|---|
| 9 | In-memory rate limiting | Per-instance; fine now, needs Redis/edge at scale |
| 10 | No `checkRevoked` on tokens | ~1h token life; enable if needed |
| 11 | No Lighthouse run | Recommend post-deploy Lighthouse audit |
| 12 | Legacy `server/` dir in repo | Dead code; delete in cleanup commit |
| 13 | No E2E session-expiry spec | Minor test gap |

## Bugs discovered this phase

**Zero code defects.** All findings are dependency hygiene, configuration gaps, or documented platform limits.

## Fixed this phase

Nothing — audit-only phase; no verified defects required code changes.
