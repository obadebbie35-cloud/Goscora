# Goscora Production Backend

A zero-dependency Node.js 22+ HTTPS proxy that keeps your football API keys and Groq AI key strictly on the server—never inside the Android APK.

## Endpoints

- `GET /health` — Server status and which providers are configured (never reveals key values).
- `GET /fixtures?date=YYYY-MM-DD` — Merged, deduplicated fixtures from SportStatsAPI and Sportmonks v3 (cached by date TTL).
- `GET /livescores` — Live scores from SportStatsAPI and Sportmonks v3 (30s cache).
- `GET /leagues` — Available competitions from connected providers (1h cache).
- `POST /predictions/analyze` — Groq AI commentary (`openai/gpt-oss-120b`) grounded strictly in Goscora's Poisson probabilities (30m cache).

## Required Server Environment Variables

Set these securely in your hosting provider's **Environment Variables** dashboard:

- `SPORTSTATSAPI_KEY` — Your SportStatsAPI Bearer key
- `SPORTMONKS_API_KEY` — Your Sportmonks v3 API token (sent as raw `Authorization` header, no `Bearer` prefix)
- `GROQ_API_KEY` — Your Groq API key

Optional:
- `GROQ_MODEL` (default: `openai/gpt-oss-120b`)
- `PORT` (default: `8080`)

## Option A — Deploy to Google Cloud Run (Recommended Always-On Option)

If you want to avoid free-tier sleep / 502 cold starts on Render, deploy `backend/` directly to **Google Cloud Run**:

1. Ensure you have a Google Cloud project with **Billing enabled** and the **Cloud Run API** + **Cloud Build API** enabled.
2. From the project root (with `gcloud` installed and authenticated), run:

```bash
gcloud run deploy goscora-backend \
  --source ./backend \
  --region europe-west1 \
  --allow-unauthenticated \
  --port 8080 \
  --set-env-vars "GROQ_MODEL=openai/gpt-oss-120b" \
  --set-secrets "SPORTSTATSAPI_KEY=SPORTSTATSAPI_KEY:latest,SPORTMONKS_API_KEY=SPORTMONKS_API_KEY:latest,GROQ_API_KEY=GROQ_API_KEY:latest"
```

*(Alternatively, set `SPORTSTATSAPI_KEY`, `SPORTMONKS_API_KEY`, and `GROQ_API_KEY` securely in the Cloud Run Console → **Edit & Deploy New Revision → Variables & Secrets**.)*

3. Verify `https://YOUR-CLOUD-RUN-URL/health` returns HTTP 200 with all three providers `true`.
4. Only **after** Cloud Run is verified end-to-end, update the app's backend URL (in **Settings → Administrator → API Management** or `DEFAULT_PRODUCTION_BACKEND_URL`) and then retire the old Render service.

## Option B — Render Deployment (Already Active)

1. Push this project to a GitHub repository.
2. Open **https://render.com** and sign in with GitHub.
3. Choose **New + → Web Service** (or **Blueprint** to auto-read `backend/render.yaml`):
   - **Root Directory:** `backend`
   - **Runtime:** `Node`
   - **Build Command:** `npm --version`
   - **Start Command:** `npm start`
   - **Health Check Path:** `/health`
4. Set `SPORTSTATSAPI_KEY`, `SPORTMONKS_API_KEY`, and `GROQ_API_KEY` in Environment Variables.

## Local Verification

```bash
node --test backend/test/server.test.js
```
