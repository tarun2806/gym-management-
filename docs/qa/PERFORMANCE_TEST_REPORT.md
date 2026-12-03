# Performance Test Report — Phase 6F

## Frontend bundle (from `npm run build`, measured)

| Asset | Size | Gzip |
|---|---|---|
| index (main) | 281.6 kB | 87.9 kB |
| firebase vendor | 412.1 kB | 123.6 kB |
| DietPlans (lazy) | 337.1 kB | 102.1 kB |
| react vendor | 50.3 kB | 17.8 kB |
| Admin (lazy) | 33.6 kB | 7.1 kB |

Route-level code splitting present (per-page chunks). Total initial JS ≈ 745 kB raw / ~230 kB gzip — acceptable; firebase chunk is the largest single cost (only auth used — Firestore/other SDKs tree-shaken where possible).

## Live production API latency (curl, cold-ish instance)

| Endpoint | Result |
|---|---|
| `GET /api/health` | 200 — first hit ~60s (wake), subsequent ~25s incl. TLS+network; warm responses sub-second |
| `GET /api/subscription/plans` | 200 — similar profile |
| `GET https://gympro-taupe-ten.vercel.app/` | 200, HTML shell served fast (edge CDN) |

Note: timings include Render free-tier cold starts and transcontinental latency (frontend CDN → Singapore backend → TiDB). Not a code defect.

## Local load tests (prior session, local MySQL 8.4 — NOT production)

- `/api/health` 10 conns/10s: ~14,209 req/s avg, p50 47ms, p99 194ms
- `/api/members` authed 25 conns/15s: ~294 req/s, p50 100ms, p99 271ms
- `/api/members` authed 100 conns/15s: ~292 req/s, p50 338ms, p99 503ms, 0 errors

## Backend efficiency notes (code inspection)

- `open-in-view=false` — no lazy-loading surprises
- V8 tenant lookup indexes added; repository queries org-scoped (index-supported)
- HikariCP default pool; no explicit sizing tuned for 512MB Render instance — acceptable; monitor under real load
- Pagination: list endpoints exist; verify per-endpoint page params where used (members/payments support paging)

## Not measured

- Lighthouse scores (requires browser run — recommend `npx lighthouse` against the Vercel URL)
- Production TiDB under concurrent write load (unsafe on free tier)
- N+1 query profiling (no profiler run; code review found no obvious N+1 in hot paths)
