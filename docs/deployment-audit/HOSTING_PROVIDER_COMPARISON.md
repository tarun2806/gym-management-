# Hosting Provider Comparison

## Frontend — React/Vite static build

| Provider | Free tier | Card? | Notes |
|---|---|---|---|
| **Vercel** | Hobby $0 — generous bandwidth/builds | No | Best Vite support, edge CDN, preview deploys, India PoPs. **Recommended.** |
| Firebase Hosting | Spark $0 | No | Already have `firebase.json` hosting config + CI deploy job; valid alternative, single-region CDN |
| Netlify | Free tier exists | No | `netlify.toml` already in repo; viable alternative |
| Cloudflare Pages | Free | No | Fast, but extra account |

## Backend — Java 25 / Spring Boot

| Provider | Free tier | Card? | Cold start | Notes |
|---|---|---|---|---|
| **Render** | 512 MB, 750 hrs/mo, spins down 15 min | No | ~1 min | Docker deploy, managed TLS, health checks, Singapore region. **Recommended for demo.** (`backend/Dockerfile` now in repo) |
| Railway | $5 trial credit | Yes | None | Usage-based; card required after trial |
| Fly.io | Limited free allowances changed | Yes (verify) | Fast machines | Good perf, more ops complexity |
| VPS (Hetzner/DO) | — | Yes | None | Cheapest always-on (~$4-5/mo) but you manage OS, TLS, deploys |

## Database — MySQL 8.4 (no replacement allowed)

| Provider | Price | Card? | Notes |
|---|---|---|---|
| **Enzonic** | $0 (3 GB/db) | **No** | MySQL 8.4, TLS, daily backups (1-day retention), scale-to-zero 5 min, US region. Demo-grade. |
| **Aiven** | $5/mo Developer | Yes | 8 GB, always-on, daily backups, managed. Launch-grade budget pick. |
| Hostim.dev | €0 claimed | Unverified | Could not independently confirm — do not rely on |
| Render/Railway MySQL | n/a | — | Render has none; Railway trial only |

## Recommendation

**Demo (₹0)**: Vercel Hobby + Render free + Enzonic free MySQL + existing Firebase.
**Launch (≈₹1,000/mo)**: Vercel Hobby + Render $7 (0.5 CPU/512 MB) + Aiven $5.
**Growth**: Render 1c-2g ($25) + Aiven Startup ($75) or equivalent; add LB/Redis only when metrics demand.
