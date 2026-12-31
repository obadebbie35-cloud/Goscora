/**
 * Loads server-side configuration strictly from process.env.
 * Never hardcode API keys in source code.
 */
export function loadConfig(env = process.env) {
  const sportStatsKey = (env.SPORTSTATSAPI_KEY || env.SPORTSTATSAPI_API_KEY || "").trim();
  const sportmonksKey = (env.SPORTMONKS_API_KEY || env.SPORTMONKS_KEY || "").trim();
  const groqKey = (env.GROQ_API_KEY || env.GROQ_KEY || "").trim();
  const groqModel = (env.GROQ_MODEL || "openai/gpt-oss-120b").trim();
  const portRaw = Number.parseInt(env.PORT || "8080", 10);
  const port = Number.isFinite(portRaw) && portRaw > 0 && portRaw <= 65535 ? portRaw : 8080;

  return {
    port,
    sportStatsKey,
    sportmonksKey,
    groqKey,
    groqModel,
    hasSportStats: sportStatsKey.length >= 8,
    hasSportmonks: sportmonksKey.length >= 8,
    hasGroq: groqKey.length >= 8,
    requestTimeoutMs: 15_000,
    maxBodyBytes: 64 * 1024,
    ttl: {
      liveMs: 30_000,
      todayMs: 120_000,
      futureMs: 600_000,
      pastMs: 1_800_000,
      leaguesMs: 3_600_000,
      aiMs: 1_800_000
    }
  };
}

/** Strips potential API keys, bearer headers, and query tokens from logs or error messages. */
export function sanitizeText(input, secrets = []) {
  let text = String(input ?? "");
  for (const s of secrets) {
    if (typeof s === "string" && s.length >= 4) {
      text = text.split(s).join("[REDACTED]");
    }
  }
  return text
    .replace(/Bearer\s+[A-Za-z0-9_.\-]+/gi, "Bearer [REDACTED]")
    .replace(/api_token=[^&\s]+/gi, "api_token=[REDACTED]")
    .slice(0, 240);
}

export function isValidIsoDate(dateStr) {
  if (typeof dateStr !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(dateStr)) return false;
  const parsed = new Date(`${dateStr}T00:00:00Z`);
  if (Number.isNaN(parsed.getTime())) return false;
  return parsed.toISOString().slice(0, 10) === dateStr;
}

export function todayUtcIso() {
  return new Date().toISOString().slice(0, 10);
}
