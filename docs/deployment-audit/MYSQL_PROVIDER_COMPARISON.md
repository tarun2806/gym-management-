# Phase 4 — MySQL 8.4 Provider Comparison

Requirement: real MySQL 8.4 (no Postgres/Vitess substitutes), persistent storage, verified TLS, backups, reachable from Render Singapore.

## Candidates

| | **Enzonic** | **Aiven MySQL Developer** |
|---|---|---|
| Signup | https://enzonic.dev — no card | https://aiven.io — billing group (card) |
| MySQL version | 8.4 LTS (advertised) | 8.4 (managed, version-selectable) |
| Price | **$0** | **$5/mo ≈ ₹440** |
| Storage | 3 GB/db, 10 GB total (published limits inconsistent — verify in console) | 8 GB |
| Compute | ≤0.25 vCPU / 512 MB | 1 CPU / 1 GB RAM dedicated VM |
| Availability | **Scales to zero after 5 min idle** — wake latency on first query | Always-on |
| TLS | Required on every connection | TLS supported |
| Backups | Daily, **1-day retention** | Daily remote backups |
| Connections | pooled limits (verify) | `max_connections` capped (~76 on old free tier; Developer higher) |
| Region | **US only today** (EU/Asia "coming") → ~250–350 ms RTT to Singapore | No region choice on Developer |
| SLA | None published | None on Developer (single node) |

## Other verified-absent options
- **Render**: no MySQL (Postgres/KeyValue only)
- **Aiven free MySQL**: **retired** — new free MySQL services cannot be created (existing die Dec 2026)
- **Hostim.dev**: free €0 claim **not independently verified** — excluded
- **freedb.tech / Railway trial**: expiry/card constraints — excluded
- **TiDB/PlanetScale**: MySQL-compatible, not MySQL 8.4 — excluded

## Recommendation

- **Demo/validation (₹0)**: **Enzonic** — acceptable for a public demo with no real data. Accept cold starts (Render sleep + DB wake can compound to minutes) and 1-day backups.
- **Launch (≈₹440/mo)**: **Aiven Developer** — always-on, proper backups, dedicated VM. This is the minimum trustworthy production database.
- Either way: create a **separate empty schema**; never point at `gympro`/`gympro_it` data.

## Latency note
US-region DB → Singapore backend ≈ 200–300 ms per round trip. Each authenticated API call already makes ~4 DB queries (membership, user sync, subscription standing, data) → adds ~0.8–1.2 s to request latency for US-hosted DB. **This is the strongest argument for Aiven or an Asia-region DB once real users arrive.** For the demo it's tolerable.
