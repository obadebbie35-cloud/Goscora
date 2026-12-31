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

## Phone-Friendly Deployment on Render (No Computer Needed)

1. Push this project to a GitHub repository.
2. Open **https://render.com** in your phone browser and sign in with GitHub.
3. Tap **New + → Web Service** and choose your Goscora repository.
4. Set:
   - **Root Directory:** `backend`
   - **Runtime:** `Node`
   - **Build Command:** `npm --version`
   - **Start Command:** `npm start`
   - **Health Check Path:** `/health`
   - *(Or tap **New + → Blueprint** to auto-read `backend/render.yaml`.)*
5. Under **Environment Variables**, add:
   - `SPORTSTATSAPI_KEY`
   - `SPORTMONKS_API_KEY`
   - `GROQ_API_KEY`
6. Tap **Create Web Service** and wait ~1–2 minutes until status shows **Live**.
7. Copy your HTTPS URL (for example: `https://goscora-backend.onrender.com`).
8. Test `https://YOUR-URL/health` in your browser to confirm `providersConfigured` shows `true`.
9. Open Goscora on your phone → **Settings → Administrator → API Management**, paste the HTTPS URL into **Production Backend Proxy**, and tap **Test Backend**.
10. Ordinary users do not need to enter any API keys—only your deployed backend URL is used.

## Local Verification

```bash
cd backend
npm test
```
