import http from "node:http";
import { fileURLToPath } from "node:url";
import { BackoffTracker, RateLimiter, TtlCache } from "./cache.js";
import { isValidIsoDate, loadConfig, sanitizeText, todayUtcIso } from "./config.js";
import {
  analyzeMatchWithGroq,
  fetchAllLeagues,
  fetchMergedFixturesByDate,
  fetchMergedLiveFixtures
} from "./providers.js";

function sendJson(res, status, payload, extraHeaders = {}, method = "GET") {
  const body = method === "HEAD" ? "" : JSON.stringify(payload);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "X-Content-Type-Options": "nosniff",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, HEAD, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Accept",
    "Cache-Control": status >= 400 ? "no-store" : "private, max-age=10",
    ...extraHeaders
  });
  res.end(body);
}

function getClientIp(req) {
  const fwd = req.headers["x-forwarded-for"];
  if (typeof fwd === "string" && fwd.trim()) {
    return fwd.split(",")[0].trim();
  }
  return req.socket?.remoteAddress || "unknown";
}

function readJsonBody(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > maxBytes) {
        reject(Object.assign(new Error("Request payload too large."), { statusCode: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        const raw = Buffer.concat(chunks).toString("utf8");
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(Object.assign(new Error("Invalid JSON body."), { statusCode: 400 }));
      }
    });
    req.on("error", () => reject(Object.assign(new Error("Failed to read request body."), { statusCode: 400 })));
  });
}

function ttlForDate(dateIso, ttl) {
  const today = todayUtcIso();
  if (dateIso === today) return ttl.todayMs;
  if (dateIso > today) return ttl.futureMs;
  return ttl.pastMs;
}

export function createGoscoraServer({ config = loadConfig(), fetchImpl = fetch } = {}) {
  const cache = new TtlCache(300);
  const backoff = new BackoffTracker();
  const readLimiter = new RateLimiter({ windowMs: 60_000, maxRequests: 60 });
  const aiLimiter = new RateLimiter({ windowMs: 60_000, maxRequests: 15 });

  const server = http.createServer(async (req, res) => {
    const method = (req.method || "GET").toUpperCase();
    try {
      if (method === "OPTIONS") {
        res.writeHead(204, {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "GET, HEAD, POST, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type, Accept",
          "Access-Control-Max-Age": "600"
        });
        return res.end();
      }

      const url = new URL(req.url || "/", "http://localhost");
      const path = url.pathname.replace(/\/+$/, "") || "/";
      const ip = getClientIp(req);

      // 1. Health check (GET and HEAD; never exposes key values)
      if ((method === "GET" || method === "HEAD") && (path === "/health" || path === "/")) {
        return sendJson(res, 200, {
          status: "ok",
          service: "goscora-backend",
          timestamp: new Date().toISOString(),
          providersConfigured: {
            sportStatsApi: config.hasSportStats,
            sportmonks: config.hasSportmonks,
            groqAi: config.hasGroq
          },
          groqModel: config.groqModel
        }, {}, method);
      }

      // 2. Competitions / leagues
      if (method === "GET" && path === "/leagues") {
        const limit = readLimiter.check(ip);
        if (!limit.allowed) {
          return sendJson(res, 429, { error: "Too many requests. Please slow down." }, { "Retry-After": String(limit.retryAfterSec) });
        }
        if (!config.hasSportStats && !config.hasSportmonks) {
          return sendJson(res, 503, { error: "No football data provider keys are configured on this server." });
        }
        const cacheKey = "leagues";
        const cached = cache.get(cacheKey);
        if (cached) {
          return sendJson(res, 200, { data: cached.leagues, meta: { cached: true, stale: false, warnings: cached.warnings } });
        }
        const result = await fetchAllLeagues(config, backoff, fetchImpl);
        if (result.leagues.length > 0) {
          cache.set(cacheKey, result, config.ttl.leaguesMs);
        } else {
          const stale = cache.getStale(cacheKey);
          if (stale && stale.leagues.length > 0) {
            return sendJson(res, 200, {
              data: stale.leagues,
              meta: { cached: true, stale: true, warnings: result.warnings }
            });
          }
        }
        return sendJson(res, 200, { data: result.leagues, meta: { cached: false, stale: false, warnings: result.warnings } });
      }

      // 3. Fixtures by UTC date (today / tomorrow / yesterday / upcoming / completed)
      if (method === "GET" && path === "/fixtures") {
        const limit = readLimiter.check(ip);
        if (!limit.allowed) {
          return sendJson(res, 429, { error: "Too many requests. Please slow down." }, { "Retry-After": String(limit.retryAfterSec) });
        }
        const dateIso = url.searchParams.get("date") || todayUtcIso();
        if (!isValidIsoDate(dateIso)) {
          return sendJson(res, 400, { error: "Query parameter 'date' must be a valid YYYY-MM-DD date." });
        }
        if (!config.hasSportStats && !config.hasSportmonks) {
          return sendJson(res, 503, { error: "No football data provider keys are configured on this server." });
        }
        const cacheKey = `fixtures_${dateIso}`;
        const cached = cache.get(cacheKey);
        if (cached) {
          return sendJson(res, 200, {
            data: cached.fixtures,
            meta: { source: "Goscora Backend", date: dateIso, providersUsed: cached.providersUsed, cached: true, stale: false, warnings: cached.warnings }
          });
        }
        const result = await fetchMergedFixturesByDate(dateIso, config, backoff, fetchImpl);
        if (result.providersUsed.length === 0 && result.warnings.length > 0) {
          const stale = cache.getStale(cacheKey);
          if (stale) {
            return sendJson(res, 200, {
              data: stale.fixtures,
              meta: { source: "Goscora Backend", date: dateIso, providersUsed: stale.providersUsed, cached: true, stale: true, warnings: result.warnings }
            });
          }
          return sendJson(res, 502, {
            error: "Unable to retrieve fixtures from configured football data providers.",
            meta: { date: dateIso, warnings: result.warnings }
          });
        }
        cache.set(cacheKey, result, ttlForDate(dateIso, config.ttl));
        return sendJson(res, 200, {
          data: result.fixtures,
          meta: { source: "Goscora Backend", date: dateIso, providersUsed: result.providersUsed, cached: false, stale: false, warnings: result.warnings }
        });
      }

      // 4. Live scores
      if (method === "GET" && path === "/livescores") {
        const limit = readLimiter.check(ip);
        if (!limit.allowed) {
          return sendJson(res, 429, { error: "Too many requests. Please slow down." }, { "Retry-After": String(limit.retryAfterSec) });
        }
        if (!config.hasSportStats && !config.hasSportmonks) {
          return sendJson(res, 503, { error: "No football data provider keys are configured on this server." });
        }
        const cacheKey = "livescores";
        const cached = cache.get(cacheKey);
        if (cached) {
          return sendJson(res, 200, {
            data: cached.fixtures,
            meta: { source: "Goscora Backend", providersUsed: cached.providersUsed, cached: true, stale: false, warnings: cached.warnings }
          });
        }
        const result = await fetchMergedLiveFixtures(config, backoff, fetchImpl);
        if (result.providersUsed.length === 0 && result.warnings.length > 0) {
          const stale = cache.getStale(cacheKey);
          if (stale) {
            return sendJson(res, 200, {
              data: stale.fixtures,
              meta: { source: "Goscora Backend", providersUsed: stale.providersUsed, cached: true, stale: true, warnings: result.warnings }
            });
          }
          return sendJson(res, 502, {
            error: "Unable to retrieve live scores from configured football data providers.",
            meta: { warnings: result.warnings }
          });
        }
        cache.set(cacheKey, result, config.ttl.liveMs);
        return sendJson(res, 200, {
          data: result.fixtures,
          meta: { source: "Goscora Backend", providersUsed: result.providersUsed, cached: false, stale: false, warnings: result.warnings }
        });
      }

      // 5. Groq AI match prediction commentary
      if (method === "POST" && path === "/predictions/analyze") {
        const limit = aiLimiter.check(ip);
        if (!limit.allowed) {
          return sendJson(res, 429, { error: "AI request rate limit reached. Please retry shortly." }, { "Retry-After": String(limit.retryAfterSec) });
        }
        let body;
        try {
          body = await readJsonBody(req, config.maxBodyBytes);
        } catch (err) {
          return sendJson(res, err.statusCode || 400, { error: sanitizeText(err.message) });
        }
        const aiCacheKey = `ai_${String(body.fixtureId || `${body.homeTeam}_${body.awayTeam}_${body.dateIso}`).slice(0, 120)}_${body.homeWinProb}_${body.drawProb}_${body.awayWinProb}`;
        const cached = cache.get(aiCacheKey);
        if (cached) {
          return sendJson(res, 200, { data: cached, meta: { cached: true } });
        }
        const outcome = await analyzeMatchWithGroq(body, config, backoff, fetchImpl);
        if (!outcome.ok) {
          return sendJson(res, outcome.status || 502, { error: outcome.error });
        }
        cache.set(aiCacheKey, outcome.data, config.ttl.aiMs);
        return sendJson(res, 200, { data: outcome.data, meta: { cached: false } });
      }

      return sendJson(res, 404, { error: "Endpoint not found." });
    } catch (err) {
      const msg = sanitizeText(err?.message || "Internal server error.", [
        config.sportStatsKey,
        config.sportmonksKey,
        config.groqKey
      ]);
      if (!res.headersSent) {
        sendJson(res, 500, { error: "Unexpected backend error.", detail: msg });
      } else if (!res.writableEnded) {
        res.end();
      }
    }
  });

  // Prevent reverse-proxy connection resets (Cloud Run / Cloudflare / Render)
  server.keepAliveTimeout = 65_000;
  server.headersTimeout = 66_000;
  server.requestTimeout = 30_000;
  return server;
}

// Start server when executed directly
const isMain = process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1];
if (isMain) {
  const cfg = loadConfig();
  const server = createGoscoraServer({ config: cfg });
  server.listen(cfg.port, "0.0.0.0", () => {
    console.log(
      `Goscora backend listening on 0.0.0.0:${cfg.port} | ` +
      `SportStatsAPI=${cfg.hasSportStats ? "ready" : "missing"} | ` +
      `Sportmonks=${cfg.hasSportmonks ? "ready" : "missing"} | ` +
      `GroqAI=${cfg.hasGroq ? "ready" : "missing"}`
    );
  });

  process.on("unhandledRejection", (reason) => {
    console.error("Unhandled rejection:", sanitizeText(reason?.message || reason, [cfg.sportStatsKey, cfg.sportmonksKey, cfg.groqKey]));
  });
  process.on("uncaughtException", (err) => {
    console.error("Uncaught exception:", sanitizeText(err?.message || err, [cfg.sportStatsKey, cfg.sportmonksKey, cfg.groqKey]));
  });

  const shutdown = () => server.close(() => process.exit(0));
  process.on("SIGTERM", shutdown);
  process.on("SIGINT", shutdown);
}
