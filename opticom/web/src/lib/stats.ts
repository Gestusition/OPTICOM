export type Range = '24h' | '7d' | '30d';
export type Bucket = { start: Date; count: number };

const SIZE: Record<Range, number> = { '24h': 24, '7d': 7, '30d': 30 };

/** Counts events per hour or per day, in local time. The last bucket is the current one. */
export function buckets(times: string[], range: Range, now = new Date()): Bucket[] {
  const result: Bucket[] = [];
  for (let back = SIZE[range] - 1; back >= 0; back--) {
    result.push({ start: start(now, range, back), count: 0 });
  }
  for (const time of times) {
    const at = new Date(time);
    const bucket = result.findLast(b => b.start <= at);
    if (bucket && at <= now) bucket.count++;
  }
  return result;
}

function start(now: Date, range: Range, back: number) {
  // Through the calendar and not by adding hours, for days on which the clock changes.
  return range === '24h'
    ? new Date(new Date(now).setMinutes(0, 0, 0) - back * 3_600_000)
    : new Date(now.getFullYear(), now.getMonth(), now.getDate() - back);
}

export type Point = { x: number; y: number };

/** A smooth line that never swings above or below its points (monotone cubic). */
export function curve(points: Point[]): string {
  if (points.length < 2) return '';
  const slope = points.slice(1).map((p, i) => (p.y - points[i].y) / (p.x - points[i].x));
  const tangent = points.map((_, i) => {
    const before = slope[i - 1] ?? slope[i];
    const after = slope[i] ?? before;
    return before * after <= 0 ? 0 : (2 * before * after) / (before + after);
  });
  return points.slice(1).reduce((path, p, i) => {
    const from = points[i];
    const third = (p.x - from.x) / 3;
    return `${path}C${r(from.x + third)},${r(from.y + tangent[i] * third)} ` +
      `${r(p.x - third)},${r(p.y - tangent[i + 1] * third)} ${r(p.x)},${r(p.y)}`;
  }, `M${r(points[0].x)},${r(points[0].y)}`);
}

const r = (n: number) => Math.round(n * 100) / 100;

/** The end of the axis: a round number with a whole number of steps. */
export function axisTop(most: number): { top: number; step: number } {
  for (const step of [1, 2, 5, 10, 20, 25, 50, 100]) {
    if (most <= step * 4) return { top: Math.max(step * Math.ceil(most / step), step * 2), step };
  }
  return { top: most, step: most };
}
