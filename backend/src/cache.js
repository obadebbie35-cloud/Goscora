/**
 * Bounded in-memory TTL cache, per-IP sliding-window rate limiter,
 * and upstream provider backoff tracker.
 */
export class TtlCache {
  constructor(maxEntries = 300) {
    this.maxEntries = maxEntries;
    this.store = new Map();
  }

  get(key, now = Date.now()) {
    const entry = this.store.get(key);
    if (!entry) return null;
    if (now >= entry.expiresAt) {
      return null;
    }
    return entry.value;
  }

  getStale(key) {
    const entry = this.store.get(key);
    return entry ? entry.value : null;
  }

  set(key, value, ttlMs, now = Date.now()) {
    if (this.store.size >= this.maxEntries && !this.store.has(key)) {
      const oldestKey = this.store.keys().next().value;
      if (oldestKey !== undefined) this.store.delete(oldestKey);
    }
    this.store.set(key, { value, expiresAt: now + ttlMs });
  }
}

export class RateLimiter {
  constructor({ windowMs = 60_000, maxRequests = 60 } = {}) {
    this.windowMs = windowMs;
    this.maxRequests = maxRequests;
    this.hits = new Map();
  }

  check(key, now = Date.now()) {
    const cutoff = now - this.windowMs;
    const prev = this.hits.get(key) || [];
    const recent = prev.filter((t) => t > cutoff);
    if (recent.length >= this.maxRequests) {
      const oldest = recent[0];
      const retryAfterSec = Math.max(1, Math.ceil((oldest + this.windowMs - now) / 1000));
      this.hits.set(key, recent);
      return { allowed: false, retryAfterSec };
    }
    recent.push(now);
    this.hits.set(key, recent);
    // Keep memory bounded under sustained traffic
    if (this.hits.size > 5_000) {
      for (const [k, list] of this.hits) {
        if (list.every((t) => t <= cutoff)) this.hits.delete(k);
      }
    }
    return { allowed: true, retryAfterSec: 0 };
  }
}

export class BackoffTracker {
  constructor() {
    this.until = new Map();
    this.attempts = new Map();
  }

  canQuery(provider, now = Date.now()) {
    return now >= (this.until.get(provider) || 0);
  }

  recordSuccess(provider) {
    this.attempts.set(provider, 0);
    this.until.delete(provider);
  }

  recordRateLimit(provider, retryAfterSec = null, now = Date.now()) {
    const attempt = (this.attempts.get(provider) || 0) + 1;
    this.attempts.set(provider, attempt);
    const delayMs = retryAfterSec && retryAfterSec > 0
      ? Math.min(retryAfterSec * 1000, 900_000)
      : Math.min(60_000 * Math.pow(2, Math.min(attempt - 1, 4)), 900_000);
    this.until.set(provider, now + delayMs);
    return Math.ceil(delayMs / 1000);
  }
}
