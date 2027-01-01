import { sanitizeText, todayUtcIso } from "./config.js";

export const SPORTSTATS_BASE = "https://api.sportstatsapi.com/api/v1";
export const SPORTMONKS_BASE = "https://api.sportmonks.com/v3/football";
export const GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";

const SPORTMONKS_FULL_INCLUDES = "participants;scores;league.country;state;statistics;lineups;venue";
const SPORTMONKS_BASIC_INCLUDES = "participants;scores;league;state";

function normalizeTeamKey(raw) {
  const cleaned = String(raw || "")
    .toLowerCase()
    .replace(/\b(fc|cf|sc|ac|afc|club|football|united|city)\b/g, "")
    .replace(/[^a-z0-9]/g, "");
  return cleaned || String(raw || "").toLowerCase().replace(/[^a-z0-9]/g, "");
}

export function buildMatchKey(dateIso, home, away) {
  return `${String(dateIso || "").slice(0, 10)}_${normalizeTeamKey(home)}_vs_${normalizeTeamKey(away)}`;
}

function parseIntOrNull(val) {
  if (val === null || val === undefined || val === "") return null;
  if (typeof val === "number" && Number.isFinite(val)) return Math.trunc(val);
  const parsed = Number.parseInt(String(val).trim(), 10);
  return Number.isFinite(parsed) ? parsed : null;
}

function parseScorePart(scoreStr, index) {
  if (!scoreStr || scoreStr === "null") return null;
  const parts = String(scoreStr).split(/[-:]/).map((s) => parseIntOrNull(s));
  return parts[index] ?? null;
}

function extractArray(payload, keys = ["data", "matches", "fixtures", "results", "response", "items", "leagues"]) {
  if (Array.isArray(payload)) return payload;
  if (!payload || typeof payload !== "object") return [];
  for (const k of keys) {
    if (Array.isArray(payload[k])) return payload[k];
  }
  const nested = payload.data || payload.response;
  if (nested && typeof nested === "object") {
    for (const k of keys) {
      if (Array.isArray(nested[k])) return nested[k];
    }
  }
  return [];
}

function safeHttpsUrl(url) {
  return typeof url === "string" && url.startsWith("https://") ? url : null;
}

function mapSportStatsStatus(raw) {
  const u = String(raw || "").toUpperCase();
  if (u.includes("LIVE") || u.includes("INPLAY") || u.includes("1H") || u.includes("2H") || u.includes("ET")) return "LIVE";
  if (u === "HT" || u.includes("HALF")) return "HALF_TIME";
  if (u.includes("FT") || u.includes("FINISH") || u.includes("COMPLET") || u.includes("ENDED") || u.includes("AET") || u.includes("PEN")) return "FINISHED";
  if (u.includes("POSTP")) return "POSTPONED";
  if (u.includes("CANCEL") || u.includes("ABAND")) return "CANCELLED";
  return "SCHEDULED";
}

function mapSportmonksStatus(stateObj, stateId) {
  const raw = `${stateObj?.state || ""} ${stateObj?.short_name || ""}`.toUpperCase();
  if ([2, 22, 23, 25].includes(stateId) || raw.includes("INPLAY") || raw.includes("LIVE") || raw.includes("1H") || raw.includes("2H")) return "LIVE";
  if (stateId === 3 || raw.includes("HT")) return "HALF_TIME";
  if ([5, 7, 8].includes(stateId) || raw.includes("FT") || raw.includes("AET")) return "FINISHED";
  if (stateId === 10 || raw.includes("POSTP")) return "POSTPONED";
  if ([11, 12, 13, 14, 15].includes(stateId) || raw.includes("CAN") || raw.includes("ABAND")) return "CANCELLED";
  return "SCHEDULED";
}

function isPlanOrIncludeError(status, bodyText) {
  const lower = String(bodyText || "").toLowerCase();
  if (status === 402) return true;
  if ([400, 403, 422].includes(status)) {
    return ["plan", "subscription", "upgrade", "tier", "include", "access", "permission"].some((w) => lower.includes(w));
  }
  return false;
}

export function normalizeSportStatsFixtures(payload, fallbackDateIso) {
  const arr = extractArray(payload);
  const out = [];
  for (const obj of arr) {
    if (!obj || typeof obj !== "object") continue;
    const homeObj = obj.home_team || obj.home || {};
    const awayObj = obj.away_team || obj.away || {};
    const homeName = String(homeObj.display_name || homeObj.name || obj.home_team_name || "").trim();
    const awayName = String(awayObj.display_name || awayObj.name || obj.away_team_name || "").trim();
    if (!homeName || !awayName) continue;

    const leagueObj = obj.league || obj.competition || {};
    const rawLeagueName = String(leagueObj.name || obj.league_name || obj.competition_name || "Football Competition");
    const rawCountry = String(leagueObj.country?.name || leagueObj.country || obj.country?.name || obj.country || "International");
    let finalCountry = rawCountry;
    let finalLeague = rawLeagueName;
    if (rawCountry.toLowerCase() === "international") {
      const m = /^([A-Za-z][A-Za-z\s\-']{1,28}):\s*(.+)$/.exec(rawLeagueName.trim());
      if (m && m[1] && m[2]) {
        finalCountry = m[1].trim();
        finalLeague = m[2].trim();
      }
    }
    const rawHt = obj.half_time_score && obj.half_time_score !== "null"
      ? String(obj.half_time_score).trim().replace(/^\[/, "").replace(/\]$/, "").trim()
      : null;

    const dateRaw = String(obj.utc_date || obj.start_date || fallbackDateIso);
    const timeRaw = obj.start_time ? String(obj.start_time) : null;
    const utcDate = dateRaw.includes("T") || dateRaw.includes(" ")
      ? dateRaw
      : timeRaw
        ? `${dateRaw.slice(0, 10)}T${timeRaw.slice(0, 8)}Z`
        : `${dateRaw.slice(0, 10)}T12:00:00Z`;

    const homeScore = parseIntOrNull(homeObj.score) ?? parseScorePart(obj.full_time_score, 0);
    const awayScore = parseIntOrNull(awayObj.score) ?? parseScorePart(obj.full_time_score, 1);

    out.push({
      id: String(obj.id || buildMatchKey(dateRaw, homeName, awayName)),
      provider: "SportStatsAPI",
      home_team: {
        name: homeName,
        score: homeScore,
        logo: safeHttpsUrl(homeObj.logo || homeObj.image_path)
      },
      away_team: {
        name: awayName,
        score: awayScore,
        logo: safeHttpsUrl(awayObj.logo || awayObj.image_path)
      },
      league: {
        id: String(leagueObj.id || leagueObj.code || obj.league_code || ""),
        name: finalLeague,
        country: finalCountry
      },
      utc_date: utcDate,
      status: mapSportStatsStatus(obj.status || obj.state),
      minute: obj.minute && obj.minute !== "null" ? String(obj.minute) : null,
      venue: obj.venue && obj.venue !== "null" ? String(obj.venue) : null,
      half_time_score: rawHt || null,
      matchKey: buildMatchKey(dateRaw, homeName, awayName)
    });
  }
  return out;
}

function findParticipant(participants, location) {
  if (!Array.isArray(participants)) return null;
  const exact = participants.find((p) => String(p?.meta?.location || "").toLowerCase() === location);
  if (exact) return exact;
  return location === "home" ? participants[0] || null : participants[1] || null;
}

function extractSportmonksScores(scores) {
  if (!Array.isArray(scores)) return { home: null, away: null, ht: null };
  let home = null;
  let away = null;
  let htHome = null;
  let htAway = null;
  for (const s of scores) {
    const desc = String(s?.description || "").toUpperCase();
    const goals = parseIntOrNull(s?.score?.goals);
    const side = String(s?.score?.participant || "").toLowerCase();
    if (goals === null) continue;
    if (desc === "CURRENT" || desc === "2ND_HALF" || desc === "FT" || home === null || away === null) {
      if (side === "home" && (desc === "CURRENT" || home === null)) home = goals;
      if (side === "away" && (desc === "CURRENT" || away === null)) away = goals;
    }
    if (desc === "1ST_HALF" || desc === "HT") {
      if (side === "home") htHome = goals;
      if (side === "away") htAway = goals;
    }
  }
  return { home, away, ht: htHome !== null && htAway !== null ? `${htHome}-${htAway}` : null };
}

export function normalizeSportmonksFixtures(payload, fallbackDateIso) {
  const arr = extractArray(payload, ["data"]);
  const out = [];
  for (const obj of arr) {
    if (!obj || typeof obj !== "object") continue;
    const home = findParticipant(obj.participants, "home");
    const away = findParticipant(obj.participants, "away");
    const fallbackNames = String(obj.name || "").split(" vs ").map((s) => s.trim());
    const homeName = String(home?.name || fallbackNames[0] || "").trim();
    const awayName = String(away?.name || fallbackNames[1] || "").trim();
    if (!homeName || !awayName) continue;

    const startingAt = String(obj.starting_at || `${fallbackDateIso} 12:00:00`);
    const utcDate = startingAt.includes("T") ? startingAt : `${startingAt.replace(" ", "T")}Z`;
    const dateIso = startingAt.slice(0, 10) || fallbackDateIso;
    const scoreInfo = extractSportmonksScores(obj.scores);
    const stateObj = obj.state || {};
    const status = mapSportmonksStatus(stateObj, parseIntOrNull(obj.state_id) ?? -1);

    out.push({
      id: String(obj.id || buildMatchKey(dateIso, homeName, awayName)),
      provider: "Sportmonks",
      home_team: {
        name: homeName,
        score: scoreInfo.home,
        logo: safeHttpsUrl(home?.image_path)
      },
      away_team: {
        name: awayName,
        score: scoreInfo.away,
        logo: safeHttpsUrl(away?.image_path)
      },
      league: {
        id: String(obj.league?.id || ""),
        name: String(obj.league?.name || "League"),
        country: String(obj.league?.country?.name || "International")
      },
      utc_date: utcDate,
      status,
      minute: status === "LIVE" && stateObj.short_name ? String(stateObj.short_name) : null,
      venue: obj.venue?.name ? String(obj.venue.name) : null,
      half_time_score: scoreInfo.ht,
      matchKey: buildMatchKey(dateIso, homeName, awayName)
    });
  }
  return out;
}

export function mergeFixtures(lists) {
  const byKey = new Map();
  for (const list of lists) {
    for (const item of list) {
      const existing = byKey.get(item.matchKey);
      if (!existing) {
        byKey.set(item.matchKey, { ...item });
      } else {
        const preferIncoming = item.provider === "Sportmonks" && existing.provider !== "Sportmonks";
        byKey.set(item.matchKey, {
          ...existing,
          home_team: {
            name: existing.home_team.name,
            score: (preferIncoming ? item.home_team.score : existing.home_team.score) ?? item.home_team.score ?? existing.home_team.score,
            logo: existing.home_team.logo || item.home_team.logo
          },
          away_team: {
            name: existing.away_team.name,
            score: (preferIncoming ? item.away_team.score : existing.away_team.score) ?? item.away_team.score ?? existing.away_team.score,
            logo: existing.away_team.logo || item.away_team.logo
          },
          league: {
            id: existing.league.id || item.league.id,
            name: existing.league.name === "League" || existing.league.name === "Football Competition" ? item.league.name : existing.league.name,
            country: existing.league.country === "International" && item.league.country !== "International" ? item.league.country : existing.league.country
          },
          status: item.status === "FINISHED" || item.status === "LIVE" ? item.status : existing.status,
          minute: item.minute || existing.minute,
          venue: existing.venue || item.venue,
          half_time_score: existing.half_time_score || item.half_time_score
        });
      }
    }
  }
  return Array.from(byKey.values()).map(({ matchKey: _drop, provider: _prov, ...clean }) => clean);
}

async function fetchWithTimeout(fetchImpl, url, options, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetchImpl(url, { ...options, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

export async function fetchSportStats(path, config, backoff, fetchImpl = fetch) {
  if (!config.hasSportStats) return { ok: false, fixtures: [], warning: "SportStatsAPI key not configured." };
  if (!backoff.canQuery("sportstats")) return { ok: false, fixtures: [], warning: "SportStatsAPI temporarily backing off after rate limit." };
  try {
    const resp = await fetchWithTimeout(
      fetchImpl,
      `${SPORTSTATS_BASE}${path}`,
      { method: "GET", headers: { Authorization: `Bearer ${config.sportStatsKey}`, Accept: "application/json" } },
      config.requestTimeoutMs
    );
    const text = await resp.text();
    if (resp.status === 429) {
      const retry = parseIntOrNull(resp.headers.get("retry-after"));
      const waitSec = backoff.recordRateLimit("sportstats", retry);
      return { ok: false, status: 429, fixtures: [], warning: `SportStatsAPI rate-limited (retry in ${waitSec}s).` };
    }
    if (!resp.ok) {
      return { ok: false, status: resp.status, fixtures: [], warning: `SportStatsAPI returned HTTP ${resp.status}.` };
    }
    backoff.recordSuccess("sportstats");
    const json = JSON.parse(text);
    return { ok: true, status: resp.status, json };
  } catch (err) {
    return {
      ok: false,
      fixtures: [],
      warning: sanitizeText(`SportStatsAPI request failed: ${err?.message || "network error"}`, [config.sportStatsKey])
    };
  }
}

export async function fetchSportmonks(pathWithQueryBuilder, config, backoff, fetchImpl = fetch) {
  if (!config.hasSportmonks) return { ok: false, fixtures: [], warning: "Sportmonks key not configured." };
  if (!backoff.canQuery("sportmonks")) return { ok: false, fixtures: [], warning: "Sportmonks temporarily backing off after rate limit." };

  const attempt = async (includes) => {
    const url = `${SPORTMONKS_BASE}${pathWithQueryBuilder(includes)}`;
    // Official Sportmonks v3 rule: raw token in Authorization header, NO "Bearer " prefix.
    const resp = await fetchWithTimeout(
      fetchImpl,
      url,
      { method: "GET", headers: { Authorization: config.sportmonksKey, Accept: "application/json" } },
      config.requestTimeoutMs
    );
    const text = await resp.text();
    return { resp, text };
  };

  try {
    let { resp, text } = await attempt(SPORTMONKS_FULL_INCLUDES);
    if (!resp.ok && isPlanOrIncludeError(resp.status, text)) {
      ({ resp, text } = await attempt(SPORTMONKS_BASIC_INCLUDES));
    }
    if (resp.status === 429) {
      const retry = parseIntOrNull(resp.headers.get("retry-after"));
      const waitSec = backoff.recordRateLimit("sportmonks", retry);
      return { ok: false, status: 429, fixtures: [], warning: `Sportmonks rate-limited (retry in ${waitSec}s).` };
    }
    if (!resp.ok) {
      return { ok: false, status: resp.status, fixtures: [], warning: `Sportmonks returned HTTP ${resp.status}.` };
    }
    backoff.recordSuccess("sportmonks");
    const json = JSON.parse(text);
    if (!json.data && json.message) {
      return { ok: false, status: 403, fixtures: [], warning: sanitizeText(json.message, [config.sportmonksKey]) };
    }
    return { ok: true, status: resp.status, json };
  } catch (err) {
    return {
      ok: false,
      fixtures: [],
      warning: sanitizeText(`Sportmonks request failed: ${err?.message || "network error"}`, [config.sportmonksKey])
    };
  }
}

export async function fetchAllLeagues(config, backoff, fetchImpl = fetch) {
  const warnings = [];
  const leagues = [];
  const [ss, sm] = await Promise.all([
    fetchSportStats("/soccer/leagues", config, backoff, fetchImpl),
    fetchSportmonks((_inc) => "/leagues?include=country&per_page=50", config, backoff, fetchImpl)
  ]);

  if (ss.ok) {
    for (const item of extractArray(ss.json, ["data", "leagues"])) {
      if (!item?.id) continue;
      leagues.push({
        id: String(item.id),
        name: String(item.name || `League ${item.id}`),
        country: String(item.country?.name || item.country || "International"),
        provider: "SportStatsAPI"
      });
    }
  } else if (ss.warning) warnings.push(ss.warning);

  if (sm.ok) {
    for (const item of extractArray(sm.json, ["data"])) {
      if (!item?.id) continue;
      leagues.push({
        id: String(item.id),
        name: String(item.name || `League ${item.id}`),
        country: String(item.country?.name || "International"),
        provider: "Sportmonks"
      });
    }
  } else if (sm.warning) warnings.push(sm.warning);

  return { leagues, warnings };
}

export async function fetchMergedFixturesByDate(dateIso, config, backoff, fetchImpl = fetch) {
  const warnings = [];
  const providersUsed = [];
  const lists = [];

  const [ss, sm] = await Promise.all([
    fetchSportStats(`/soccer/matches?date=${encodeURIComponent(dateIso)}`, config, backoff, fetchImpl),
    fetchSportmonks((inc) => `/fixtures/date/${encodeURIComponent(dateIso)}?per_page=50&include=${encodeURIComponent(inc)}`, config, backoff, fetchImpl)
  ]);

  if (ss.ok) {
    providersUsed.push("SportStatsAPI");
    lists.push(normalizeSportStatsFixtures(ss.json, dateIso));
  } else if (ss.warning) warnings.push(ss.warning);

  if (sm.ok) {
    providersUsed.push("Sportmonks");
    lists.push(normalizeSportmonksFixtures(sm.json, dateIso));
  } else if (sm.warning) warnings.push(sm.warning);

  return { fixtures: mergeFixtures(lists), providersUsed, warnings };
}

const SPORTSTATS_LIVE_FORBIDDEN_KEY = "sportstats_live_403";

export async function fetchMergedLiveFixtures(config, backoff, fetchImpl = fetch) {
  const today = todayUtcIso();
  const warnings = [];
  const providersUsed = [];
  const lists = [];

  const allowSportStatsLive = backoff.canQuery(SPORTSTATS_LIVE_FORBIDDEN_KEY);
  const ssPromise = allowSportStatsLive
    ? fetchSportStats("/soccer/matches/live", config, backoff, fetchImpl)
    : Promise.resolve({ ok: false, status: 403, fixtures: [], warning: "SportStatsAPI live feed restricted on current plan (cooling down)." });

  const [ss, sm] = await Promise.all([
    ssPromise,
    fetchSportmonks((inc) => `/livescores?include=${encodeURIComponent(inc)}`, config, backoff, fetchImpl)
  ]);

  if (ss.ok) {
    backoff.recordSuccess(SPORTSTATS_LIVE_FORBIDDEN_KEY);
    providersUsed.push("SportStatsAPI");
    lists.push(normalizeSportStatsFixtures(ss.json, today));
  } else {
    if (ss.status === 403 && allowSportStatsLive) {
      backoff.recordRateLimit(SPORTSTATS_LIVE_FORBIDDEN_KEY, 600);
    }
    if (ss.warning) warnings.push(ss.warning);
  }

  if (sm.ok) {
    providersUsed.push("Sportmonks");
    lists.push(normalizeSportmonksFixtures(sm.json, today));
  } else if (sm.warning) warnings.push(sm.warning);

  return { fixtures: mergeFixtures(lists), providersUsed, warnings };
}

function cleanStr(val, maxLen = 100) {
  return String(val ?? "").replace(/[\u0000-\u001F\u007F]/g, " ").trim().slice(0, maxLen);
}

function clampNum(val, min, max, fallback) {
  const n = Number(val);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, n));
}

export async function analyzeMatchWithGroq(input, config, backoff, fetchImpl = fetch) {
  if (!config.hasGroq) {
    return { ok: false, status: 503, error: "Groq AI is not configured on this server." };
  }
  if (!backoff.canQuery("groq")) {
    return { ok: false, status: 429, error: "Groq AI is temporarily rate-limited. Please retry shortly." };
  }

  const homeTeam = cleanStr(input.homeTeam, 80);
  const awayTeam = cleanStr(input.awayTeam, 80);
  if (!homeTeam || !awayTeam) {
    return { ok: false, status: 400, error: "homeTeam and awayTeam are required." };
  }

  const competition = cleanStr(input.competition, 80) || "Football Competition";
  const country = cleanStr(input.country, 60) || "International";
  const dateIso = cleanStr(input.dateIso, 20) || todayUtcIso();
  const homeXg = clampNum(input.homeXg, 0, 10, 1.2);
  const awayXg = clampNum(input.awayXg, 0, 10, 1.0);
  const homeWinProb = Math.round(clampNum(input.homeWinProb, 0, 100, 34));
  const drawProb = Math.round(clampNum(input.drawProb, 0, 100, 33));
  const awayWinProb = Math.round(clampNum(input.awayWinProb, 0, 100, 33));
  const over25Prob = Math.round(clampNum(input.over25Prob, 0, 100, 50));
  const under25Prob = Math.round(clampNum(input.under25Prob, 0, 100, 50));
  const bttsYesProb = Math.round(clampNum(input.bttsYesProb, 0, 100, 50));
  const bttsNoProb = Math.round(clampNum(input.bttsNoProb, 0, 100, 50));
  const dc1XProb = Math.round(clampNum(input.dc1XProb, 0, 100, 67));
  const dcX2Prob = Math.round(clampNum(input.dcX2Prob, 0, 100, 66));
  const dc12Prob = Math.round(clampNum(input.dc12Prob, 0, 100, 67));
  const confidence = cleanStr(input.confidence, 20) || "Low";
  const dataCompletenessPct = Math.round(clampNum(input.dataCompletenessPct, 0, 100, 35));

  const userPrompt = [
    `MATCH: ${homeTeam} (Home) vs ${awayTeam} (Away)`,
    `COMPETITION: ${competition} (${country}) | DATE (UTC): ${dateIso}`,
    `PRE-CALCULATED POISSON MODEL (DO NOT MODIFY):`,
    `- Expected goals (xG): ${homeTeam} ${homeXg.toFixed(2)} vs ${awayTeam} ${awayXg.toFixed(2)}`,
    `- 1X2: Home ${homeWinProb}% | Draw ${drawProb}% | Away ${awayWinProb}%`,
    `- Over/Under 2.5: Over ${over25Prob}% | Under ${under25Prob}%`,
    `- BTTS: Yes ${bttsYesProb}% | No ${bttsNoProb}%`,
    `- Double Chance: 1X ${dc1XProb}% | X2 ${dcX2Prob}% | 12 ${dc12Prob}%`,
    `- Confidence: ${confidence} (${dataCompletenessPct}% data completeness)`
  ].join("\n");

  const payload = {
    model: config.groqModel,
    temperature: 0.3,
    max_completion_tokens: 700,
    reasoning_effort: "low",
    response_format: { type: "json_object" },
    messages: [
      {
        role: "system",
        content: `You are Goscora's football analytics interpreter. Analyze ONLY the supplied fixture data and pre-calculated Poisson probabilities. Never invent injuries, lineups, or missing stats. Never override the supplied percentages. Use pure analytical language with no gambling encouragement. Return ONLY a JSON object with keys: "summary", "matchWinnerReason", "goalsReason", "bttsReason", "doubleChanceReason", "keyFactors" (array of 3 short strings), "upsetRisk".`
      },
      { role: "user", content: userPrompt }
    ]
  };

  try {
    const resp = await fetchWithTimeout(
      fetchImpl,
      GROQ_ENDPOINT,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${config.groqKey}`,
          "Content-Type": "application/json",
          Accept: "application/json"
        },
        body: JSON.stringify(payload)
      },
      config.requestTimeoutMs
    );
    const raw = await resp.text();
    if (resp.status === 429) {
      const retry = parseIntOrNull(resp.headers.get("retry-after"));
      const waitSec = backoff.recordRateLimit("groq", retry);
      return { ok: false, status: 429, error: `Groq AI rate-limited. Retry in ${waitSec}s.` };
    }
    if (!resp.ok) {
      return { ok: false, status: resp.status, error: `Groq AI returned HTTP ${resp.status}.` };
    }
    backoff.recordSuccess("groq");
    const root = JSON.parse(raw);
    const content = root?.choices?.[0]?.message?.content?.trim();
    if (!content) {
      return { ok: false, status: 502, error: "Groq AI returned an empty response." };
    }
    const parsed = parseJsonObject(content);
    if (!parsed) {
      return { ok: false, status: 502, error: "Groq AI returned invalid structured JSON." };
    }
    const factors = Array.isArray(parsed.keyFactors)
      ? parsed.keyFactors.map((f) => cleanStr(f, 140)).filter(Boolean).slice(0, 5)
      : [];
    return {
      ok: true,
      data: {
        summary: cleanStr(parsed.summary, 600),
        matchWinnerReason: cleanStr(parsed.matchWinnerReason, 400),
        goalsReason: cleanStr(parsed.goalsReason, 400),
        bttsReason: cleanStr(parsed.bttsReason, 400),
        doubleChanceReason: cleanStr(parsed.doubleChanceReason, 400),
        keyFactors: factors,
        upsetRisk: cleanStr(parsed.upsetRisk, 400),
        model: cleanStr(root.model || config.groqModel, 80)
      }
    };
  } catch (err) {
    return {
      ok: false,
      status: 502,
      error: sanitizeText(`Groq AI request failed: ${err?.message || "network error"}`, [config.groqKey])
    };
  }
}

function parseJsonObject(content) {
  try { return JSON.parse(content); } catch { /* fall through */ }
  const start = content.indexOf("{");
  const end = content.lastIndexOf("}");
  if (start >= 0 && end > start) {
    try { return JSON.parse(content.slice(start, end + 1)); } catch { return null; }
  }
  return null;
}
