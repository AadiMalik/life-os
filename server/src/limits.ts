/** Fixed-window counters in memory: enough for one small server. */
export class RateLimit {
  private readonly hits = new Map<string, { start: number; n: number }>();
  private readonly max: number;
  private readonly windowMs: number;

  constructor(max: number, windowMs: number) {
    this.max = max;
    this.windowMs = windowMs;
  }

  /** True when [key] may go ahead now. */
  take(key: string, now: number, cost = 1): boolean {
    const w = this.hits.get(key);
    if (!w || now - w.start >= this.windowMs) {
      this.hits.set(key, { start: now, n: cost });
      if (this.hits.size > 50_000) this.sweep(now);
      return cost <= this.max;
    }
    if (w.n + cost > this.max) return false;
    w.n += cost;
    return true;
  }

  private sweep(now: number) {
    for (const [k, w] of this.hits) if (now - w.start >= this.windowMs) this.hits.delete(k);
  }
}
