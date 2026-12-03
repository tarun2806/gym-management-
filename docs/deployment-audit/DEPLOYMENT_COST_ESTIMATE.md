# Deployment Cost Estimate (INR, indicative — not guaranteed pricing)

FX assumption: 1 USD ≈ ₹84–88. Prices are provider list prices at audit time; verify before purchase.

## Scenario A — Demo (₹0/month)

| Item | Cost |
|---|---|
| Vercel Hobby | $0 |
| Render free web service | $0 (512 MB, spins down, 750 hrs/mo) |
| Enzonic MySQL free | $0 (3 GB, scale-to-zero, US region) |
| Firebase Spark (Auth) | $0 (generous free tier) |
| Domain | optional ₹0–800/yr |
| **Total** | **≈ ₹0/month** (+ optional domain) |

Caveats: cold starts (Render ~1 min + DB wake), 1-day DB backups, no SLA, US-region DB latency.

## Scenario B — Recommended small SaaS launch (≈ ₹1,000–1,300/month)

| Item | Cost |
|---|---|
| Vercel Hobby | $0 |
| Render 0.5c-512mb | $7/mo ≈ ₹620 |
| Aiven MySQL Developer | $5/mo ≈ ₹440 |
| Firebase Spark | $0 (Blaze needed only if exceeding free quotas — Auth/Firestore usage here stays minimal) |
| Domain | ~₹100/mo amortized |
| **Total** | **≈ ₹1,100–1,300/month** |

## Scenario C — Growth-ready (≈ ₹8,000–12,000/month)

| Item | Cost |
|---|---|
| Vercel Pro (if needed) | $20/mo ≈ ₹1,750 |
| Render 1c-2g | $25/mo ≈ ₹2,200 |
| Managed MySQL (Aiven Startup-class or equivalent) | $75+/mo ≈ ₹6,600+ |
| Optional: Redis/Key Value, second region, monitoring | variable |
| **Total** | **≈ ₹10,000+/month** |

Only adopt C when load tests on B show sustained saturation.
