import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { loadConfig, sanitizeText } from "../src/config.js";
import { createGoscoraServer } from "../src/server.js";

let server;
afterEach(async () => {
  if (server) {
    await new Promise((resolve) => server.close(resolve));
    server = null;
  }
});

async function startTestServer(env = {}, fetchImpl = fetch) {
  const config = loadConfig({ PORT: "0", ...env });
  server = createGoscoraServer({ config, fetchImpl });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  return `http://127.0.0.1:${port}`;
}

test("health reports provider readiness without leaking secrets", async () => {
  const base = await startTestServer({
    SPORTSTATSAPI_KEY: "ss_secret_token_123",
    SPORTMONKS_API_KEY: "sm_secret_token_456",
    GROQ_API_KEY: ""
  });
  const res = await fetch(`${base}/health`);
  assert.equal(res.status, 200);
  const text = await res.text();
  assert.ok(!text.includes("ss_secret_token_123"));
  assert.ok(!text.includes("sm_secret_token_456"));
  const body = JSON.parse(text);
  assert.equal(body.status, "ok");
  assert.deepEqual(body.providersConfigured, {
    sportStatsApi: true,
    sportmonks: true,
    groqAi: false
  });
});

test("rejects invalid date parameters and missing provider config honestly", async () => {
  const base = await startTestServer({});
  const bad = await fetch(`${base}/fixtures?date=not-a-date`);
  assert.equal(bad.status, 400);

  const missing = await fetch(`${base}/fixtures?date=2026-12-31`);
  assert.equal(missing.status, 503);
});

test("merges duplicates, enforces raw Sportmonks header, downgrades 422 includes, and caches", async () => {
  const calls = [];
  const mockFetch = async (url, opts) => {
    calls.push({ url, auth: opts?.headers?.Authorization });
    if (url.includes("api.sportstatsapi.com")) {
      return new Response(JSON.stringify({
        data: [{
          id: "ss1",
          home_team: { name: "Arsenal FC", score: 1 },
          away_team: { name: "Chelsea", score: 0 },
          league: { id: "pl", name: "Premier League", country: "England" },
          utc_date: "2026-12-31T15:00:00Z",
          status: "LIVE",
          minute: "34"
        }]
      }), { status: 200 });
    }
    if (url.includes("api.sportmonks.com") && url.includes("lineups")) {
      return new Response(JSON.stringify({ message: "You do not have access to include lineups" }), { status: 422 });
    }
    if (url.includes("api.sportmonks.com")) {
      return new Response(JSON.stringify({
        data: [{
          id: 99,
          starting_at: "2026-12-31 15:00:00",
          state_id: 2,
          state: { state: "INPLAY_1ST_HALF", short_name: "36'" },
          participants: [
            { name: "Arsenal", meta: { location: "home" } },
            { name: "Chelsea FC", meta: { location: "away" } }
          ],
          scores: [
            { description: "CURRENT", score: { participant: "home", goals: 2 } },
            { description: "CURRENT", score: { participant: "away", goals: 0 } }
          ],
          league: { id: 8, name: "Premier League", country: { name: "England" } }
        }]
      }), { status: 200 });
    }
    return new Response("not found", { status: 404 });
  };

  const base = await startTestServer({
    SPORTSTATSAPI_KEY: "ss_test_key_999",
    SPORTMONKS_API_KEY: "sm_test_key_888"
  }, mockFetch);

  const first = await fetch(`${base}/fixtures?date=2026-12-31`).then((r) => r.json());
  assert.equal(first.data.length, 1);
  assert.equal(first.data[0].home_team.score, 2); // Sportmonks live update merged
  assert.equal(first.meta.cached, false);

  const smCall = calls.find((c) => c.url.includes("api.sportmonks.com"));
  assert.equal(smCall.auth, "sm_test_key_888"); // NO Bearer prefix!
  const ssCall = calls.find((c) => c.url.includes("api.sportstatsapi.com"));
  assert.equal(ssCall.auth, "Bearer ss_test_key_999");

  const callsBeforeCache = calls.length;
  const second = await fetch(`${base}/fixtures?date=2026-12-31`).then((r) => r.json());
  assert.equal(second.meta.cached, true);
  assert.equal(calls.length, callsBeforeCache);
});

test("proxies Groq AI commentary cleanly and sanitizes secrets", async () => {
  const mockFetch = async (_url, opts) => {
    assert.equal(opts.headers.Authorization, "Bearer groq_test_key_777");
    return new Response(JSON.stringify({
      model: "openai/gpt-oss-120b",
      choices: [{
        message: {
          content: JSON.stringify({
            summary: "Balanced fixture grounded in supplied xG.",
            matchWinnerReason: "Home holds a slight edge.",
            goalsReason: "Moderate scoring expected.",
            bttsReason: "Both sides have scoring potential.",
            doubleChanceReason: "1X carries broad coverage.",
            keyFactors: ["Home xG edge", "Balanced form", "Moderate total goals"],
            upsetRisk: "High draw variance."
          })
        }
      }]
    }), { status: 200 });
  };

  const base = await startTestServer({ GROQ_API_KEY: "groq_test_key_777" }, mockFetch);
  const res = await fetch(`${base}/predictions/analyze`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      fixtureId: "f1",
      homeTeam: "Ajax",
      awayTeam: "PSV",
      homeXg: 1.5,
      awayXg: 1.2,
      homeWinProb: 44,
      drawProb: 27,
      awayWinProb: 29
    })
  });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.data.model, "openai/gpt-oss-120b");
  assert.equal(body.data.keyFactors.length, 3);

  const scrubbed = sanitizeText("Bearer groq_test_key_777 api_token=xyz123", ["groq_test_key_777"]);
  assert.ok(!scrubbed.includes("groq_test_key_777"));
  assert.ok(!scrubbed.includes("xyz123"));
});

test("supports HEAD /health and OPTIONS CORS preflight", async () => {
  const base = await startTestServer({
    SPORTSTATSAPI_KEY: "ss_secret_token_123",
    SPORTMONKS_API_KEY: "sm_secret_token_456"
  });

  const headRes = await fetch(`${base}/health`, { method: "HEAD" });
  assert.equal(headRes.status, 200);
  const headText = await headRes.text();
  assert.equal(headText, "");
  assert.equal(headRes.headers.get("access-control-allow-origin"), "*");

  const optRes = await fetch(`${base}/fixtures`, { method: "OPTIONS" });
  assert.equal(optRes.status, 204);
  assert.equal(optRes.headers.get("access-control-allow-origin"), "*");
  assert.ok((optRes.headers.get("access-control-allow-methods") || "").includes("HEAD"));
});

test("serves stale cached fixtures with meta.stale when upstream later returns 502", async () => {
  let failUpstream = false;
  const mockFetch = async (url) => {
    if (failUpstream) {
      return new Response("upstream down", { status: 502 });
    }
    if (url.includes("api.sportstatsapi.com")) {
      return new Response(JSON.stringify({
        data: [{
          id: "st1",
          home_team: { name: "Arsenal", score: 1 },
          away_team: { name: "Liverpool", score: 1 },
          league: { id: "pl", name: "England: Premier League", country: "International" },
          utc_date: "2027-01-01T15:00Z",
          half_time_score: "[1-0]",
          status: "LIVE"
        }]
      }), { status: 200 });
    }
    return new Response(JSON.stringify({ data: [] }), { status: 200 });
  };

  const config = loadConfig({
    PORT: "0",
    SPORTSTATSAPI_KEY: "ss_test_key_stale",
    SPORTMONKS_API_KEY: "sm_test_key_stale"
  });
  config.ttl.todayMs = 15;
  server = createGoscoraServer({ config, fetchImpl: mockFetch });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  const today = new Date().toISOString().slice(0, 10);

  const first = await fetch(`${base}/fixtures?date=${today}`).then((r) => r.json());
  assert.equal(first.data.length, 1);
  assert.equal(first.meta.stale, false);
  assert.equal(first.data[0].league.country, "England");
  assert.equal(first.data[0].league.name, "Premier League");
  assert.equal(first.data[0].half_time_score, "1-0");

  await new Promise((r) => setTimeout(r, 30));
  failUpstream = true;

  const secondRes = await fetch(`${base}/fixtures?date=${today}`);
  assert.equal(secondRes.status, 200);
  const second = await secondRes.json();
  assert.equal(second.data.length, 1);
  assert.equal(second.meta.stale, true);
  assert.equal(second.meta.cached, true);
  assert.ok(second.meta.warnings.length > 0);
});

test("cools down SportStatsAPI live endpoint after HTTP 403 while keeping Sportmonks active", async () => {
  let ssLiveCalls = 0;
  let smLiveCalls = 0;
  const mockFetch = async (url) => {
    if (url.includes("api.sportstatsapi.com/api/v1/soccer/matches/live")) {
      ssLiveCalls += 1;
      return new Response(JSON.stringify({ message: "Forbidden" }), { status: 403 });
    }
    if (url.includes("api.sportmonks.com/v3/football/livescores")) {
      smLiveCalls += 1;
      return new Response(JSON.stringify({ data: [] }), { status: 200 });
    }
    return new Response("not found", { status: 404 });
  };

  const config = loadConfig({
    PORT: "0",
    SPORTSTATSAPI_KEY: "ss_test_key_403",
    SPORTMONKS_API_KEY: "sm_test_key_ok"
  });
  config.ttl.liveMs = 15;
  server = createGoscoraServer({ config, fetchImpl: mockFetch });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;

  const first = await fetch(`${base}/livescores`).then((r) => r.json());
  assert.deepEqual(first.meta.providersUsed, ["Sportmonks"]);
  assert.equal(ssLiveCalls, 1);
  assert.equal(smLiveCalls, 1);

  await new Promise((r) => setTimeout(r, 30));

  const second = await fetch(`${base}/livescores`).then((r) => r.json());
  assert.deepEqual(second.meta.providersUsed, ["Sportmonks"]);
  assert.equal(ssLiveCalls, 1); // Still cooled down — not hammered again!
  assert.equal(smLiveCalls, 2);
});

