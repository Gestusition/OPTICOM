import { expect, test } from 'vitest';
import { axisTop, buckets, curve } from './stats';

const now = new Date(2027, 0, 10, 15, 30);
const at = (day: number, hour: number, minute = 0) => new Date(2027, 0, day, hour, minute).toISOString();

test('counts per day, with today as the last one', () => {
  const result = buckets([at(10, 0), at(10, 15), at(9, 23, 59), at(4, 0), at(3, 23), at(11, 1)], '7d', now);
  expect(result.map(b => b.count)).toEqual([1, 0, 0, 0, 0, 1, 2]);
  expect(result[6].start).toEqual(new Date(2027, 0, 10));
});

test('counts per hour', () => {
  const result = buckets([at(10, 15, 29), at(10, 14, 59), at(9, 16, 0), at(9, 15, 59)], '24h', now);
  expect(result).toHaveLength(24);
  expect([result[23].count, result[22].count, result[0].count]).toEqual([1, 1, 1]);
});

test('the line stays between its points', () => {
  const path = curve([{ x: 0, y: 10 }, { x: 10, y: 10 }, { x: 20, y: 0 }, { x: 30, y: 10 }]);
  const ys = [...path.matchAll(/,(-?[\d.]+)/g)].map(m => Number(m[1]));
  expect(Math.min(...ys)).toBeGreaterThanOrEqual(0);
  expect(Math.max(...ys)).toBeLessThanOrEqual(10);
});

test('the axis ends on a whole step', () => {
  expect(axisTop(0)).toEqual({ top: 2, step: 1 });
  expect(axisTop(3)).toEqual({ top: 3, step: 1 });
  expect(axisTop(7)).toEqual({ top: 8, step: 2 });
  expect(axisTop(100)).toEqual({ top: 100, step: 25 });
});
