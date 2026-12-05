# Round 19 — Website Performance & Responsiveness Audit

Date: 2026-12-05 · Scope: measured baseline + confirmed fixes only · Verdict: **CONDITIONAL PASS** (local measurements solid; authenticated-route and Lighthouse metrics BLOCKED)

## 1. Baseline measurements

### Bundle (vite build, production)

| Chunk | Size | gzip |
|---|---|---|
| `index` (entry: App, contexts, Layout, Login, services) | 286.0 kB | 89.3 kB |
| `firebase` (manualChunk: app/auth/firestore) | 107.0 kB | 31.9 kB |
| `react` (manualChunk: react-dom/router) | 50.3 kB | 17.8 kB |
| `DietPlans` (lazy route; includes recharts) | 337.1 kB | 102.1 kB |
| All other routes | 8–43 kB each | 2.3–9.1 kB |

Total `dist`: 5.5 MB (65 JS chunks). Route-level `React.lazy` already in place for every page; recharts is correctly isolated to the DietPlans chunk.

### Runtime (Playwright/Chromium, `vite preview` of production build, localhost)

| Route | FCP | LCP | CLS |
|---|---|---|---|
| `/login` | 1196 ms | 1196 ms | 0.005 |
| `/` (marketing, anonymous) | 472 ms | 472 ms | 0.000 |

Note: localhost preview excludes network latency, TLS, and Firebase init cost; treat as a **floor**, not a production guarantee. INP not measurable via this probe — recorded as not measured rather than invented.

### API

- Prod `GET /api/health`: 200 in ~0.42 s (warm).
- Frontend `api()` already enforces `AbortSignal.timeout(20s)` per request.

## 2. Root causes found & fixed

| # | Finding | Fix |
|---|---|---|
| P1 | Post-login identity resolution issued **2–4 serial profile GETs** (login pre-fetch + mapUser + onAuthStateChanged duplicate + retry) — up to ~60 s stall on cold backends | Per-uid in-flight dedup; single bounded profile attempt; non-blocking profile PUT in Google flow |
| P2 | Network failures surfaced as raw `TypeError: Failed to fetch` with no distinction from HTTP errors | `api()` maps network/timeout → `ApiError(0)`; Member Portal renders distinct messages |
| P3 | Member Portal refetched nothing on account switch and kept stale data | Effect deps on `user.id`; org context hard-resets on uid change |
| P4 | Silent degraded identity (profile fetch fail → `role="member"`) caused wrong dashboard + fetch storm | `profileError` flag + `unavailable` route state + `refreshProfile()` retry |

## 3. Optimizations assessed but NOT applied (with reasons)

- **Route lazy-loading**: already complete — every page is `React.lazy` + `Suspense`; recharts isolated to its route chunk.
- **Bundle splitting of `index` (286 kB)**: contents are eager necessities (router, contexts, Layout, Login, lucide icons, services). No measured evidence of a removable hot-path dependency; further splitting would be speculative.
- **DietPlans 337 kB chunk**: only loads on `/diet-plans`; dynamic-importing recharts inside the page would shave initial parse for that route only — deferred (no measured user impact; route is staff-facing).
- **Google Fonts render-blocking stylesheet**: standard practice; preconnect already present. Not changed (CLS/FCP already within budget locally).
- **API response caching**: deliberately not added — user/org-scoped data must not be cached across identities (spec prohibition).

## 4. Before / after (this round's perf-relevant changes)

- Login identity resolution: worst case ~60 s serial → single ≤20 s bounded fetch, deduplicated across concurrent auth events.
- Duplicate `/api/me/profile` calls per login: 2–3 → 1.
- Failed-fetch UX: indistinguishable spinner/error → explicit states with retry.

## 5. Test results

- Vitest **213/213** (+25: api errors, routing matrix, auth dedup/degraded/retry, account-switch isolation, portal error classes)
- ESLint: 0 errors · `vite build`: success · Backend `mvn test`: **287/287** (unchanged)

## 6. BLOCKED / not measured

- **Lighthouse scores**: not run (no Lighthouse CLI; Chromium probe used instead — numbers above).
- **Authenticated dashboard LCP/INP**: requires Firebase test credentials — BLOCKED.
- **Production-network timings**: Vercel/Render edge latency not measurable from this environment.
- **Playwright e2e suite**: not run this round (requires live backend + Firebase auth fixtures).

## 7. Remaining bottlenecks

- Render free-tier cold starts dominate real-world auth latency — infrastructure, not code.
- `index` entry chunk (89 kB gzip) is the largest always-loaded asset; acceptable but the next optimization target if budgets tighten.
- Other dashboard pages lack the account-switch refetch hardening applied to Member Portal (scoped out; noted for follow-up).
