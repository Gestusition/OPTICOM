import { useId, useRef, useState } from 'react';
import { axisTop, type Bucket, curve, type Range } from '@/lib/stats';

const LINE = { strokeWidth: 2.2, strokeLinecap: 'round', strokeLinejoin: 'round', fill: 'none' } as const;

/** The course of a number in a small card. The number itself stands next to it. */
export function Sparkline({ counts, color }: { counts: number[]; color: string }) {
  const id = useId();
  const top = Math.max(...counts, 1);
  const points = counts.map((n, i) => ({ x: (i / (counts.length - 1)) * 100, y: 36 - (n / top) * 32 }));
  const line = curve(points);
  return (
    <svg viewBox="0 0 100 40" preserveAspectRatio="none" aria-hidden className="h-10 w-full">
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor={color} stopOpacity=".28" />
          <stop offset="1" stopColor={color} stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={`${line}V40H0Z`} fill={`url(#${id})`} />
      <path d={line} {...LINE} stroke={color} vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

const W = 640;
const H = 250;
const PLOT = { left: 34, right: 14, top: 14, bottom: 30 };

function label(start: Date, range: Range, full = false) {
  if (range === '24h') {
    const hour = start.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
    return full ? `${hour} to ${new Date(+start + 3_600_000).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}` : hour;
  }
  return start.toLocaleDateString('en-GB', full || range === '7d'
    ? { weekday: full ? 'long' : 'short', ...(full && { day: 'numeric', month: 'long' }) }
    : { day: 'numeric', month: 'short' });
}

const rings = (n: number) => `${n} ${n === 1 ? 'ring' : 'rings'}`;

/** Rings over time. Point at it, or use the arrow keys, to read single values. */
export function RingChart({ data, range }: { data: Bucket[]; range: Range }) {
  const id = useId();
  const plot = useRef<HTMLDivElement>(null);
  const [chosen, setChosen] = useState<number>();
  const { top, step } = axisTop(Math.max(...data.map(b => b.count)));
  const x = (i: number) => PLOT.left + (i / (data.length - 1)) * (W - PLOT.left - PLOT.right);
  const y = (n: number) => H - PLOT.bottom - (n / top) * (H - PLOT.top - PLOT.bottom);
  const line = curve(data.map((b, i) => ({ x: x(i), y: y(b.count) })));
  const every = range === '7d' ? 1 : range === '24h' ? 6 : 7;
  const active = chosen === undefined ? undefined : data[chosen];

  function choose(clientX: number) {
    const box = plot.current!.getBoundingClientRect();
    const at = ((clientX - box.left) / box.width) * W;
    const i = Math.round(((at - PLOT.left) / (W - PLOT.left - PLOT.right)) * (data.length - 1));
    setChosen(Math.min(Math.max(i, 0), data.length - 1));
  }

  return (
    <div>
      <div
        ref={plot} role="slider" tabIndex={0} aria-label="Rings over time"
        aria-valuemin={0} aria-valuemax={data.length - 1} aria-valuenow={chosen ?? data.length - 1}
        aria-valuetext={(b => `${label(b.start, range, true)}: ${rings(b.count)}`)(active ?? data[data.length - 1])}
        className="relative touch-pan-y rounded-lg outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
        onPointerMove={e => choose(e.clientX)} onPointerDown={e => choose(e.clientX)}
        onPointerLeave={() => setChosen(undefined)} onBlur={() => setChosen(undefined)}
        onKeyDown={e => {
          const move = { ArrowLeft: -1, ArrowRight: 1 }[e.key];
          if (!move) return;
          e.preventDefault();
          setChosen(old => Math.min(Math.max((old ?? data.length - 1) + (old === undefined ? 0 : move), 0), data.length - 1));
        }}
      >
        <svg viewBox={`0 0 ${W} ${H}`} aria-hidden className="block w-full overflow-visible max-sm:hidden">
          <Plot />
        </svg>
        {/* A phone is narrow: the same plot, with letters that stay readable. */}
        <svg viewBox={`0 0 ${W} ${H}`} aria-hidden className="block w-full overflow-visible sm:hidden">
          <Plot big />
        </svg>
        {active && (
          <div
            className="pointer-events-none absolute top-0 -translate-x-1/2 rounded-lg bg-foreground px-3 py-1.5 text-center text-xs whitespace-nowrap text-white shadow-card"
            style={{ left: `${Math.min(Math.max((x(chosen!) / W) * 100, 18), 82)}%` }}
          >
            <b>{rings(active.count)}</b><br />{label(active.start, range, true)}
          </div>
        )}
      </div>
      <details className="mt-2 text-[0.82rem]">
        <summary className="w-fit cursor-pointer py-1 text-muted-foreground">Show as a table</summary>
        <table className="mt-1 w-full max-w-sm">
          <thead className="text-left text-muted-foreground"><tr><th className="font-medium">Time</th><th className="text-right font-medium">Rings</th></tr></thead>
          <tbody>
            {data.filter(b => b.count).map(b => (
              <tr key={+b.start} className="border-t"><td className="py-1.5">{label(b.start, range, true)}</td><td className="text-right tabular-nums">{b.count}</td></tr>
            ))}
            {!data.some(b => b.count) && <tr className="border-t"><td className="py-1.5">Nobody rang in this time</td><td className="text-right">0</td></tr>}
          </tbody>
        </table>
      </details>
    </div>
  );

  function Plot({ big }: { big?: boolean }) {
    const text = { fontSize: big ? 21 : 13, fill: 'var(--muted-foreground)' };
    const gradient = id + (big ? 'b' : 's');
    return (
      <>
        <defs>
          <linearGradient id={gradient} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="var(--primary)" stopOpacity=".3" />
            <stop offset="1" stopColor="var(--primary)" stopOpacity=".02" />
          </linearGradient>
        </defs>
        {Array.from({ length: Math.round(top / step) + 1 }, (_, i) => i * step).map(n => (
          <g key={n}>
            <line x1={PLOT.left} x2={W - PLOT.right} y1={y(n)} y2={y(n)} stroke="var(--border)" />
            <text x={PLOT.left - 9} y={y(n) + (big ? 7 : 4.5)} textAnchor="end" {...text}>{n}</text>
          </g>
        ))}
        {data.map((b, i) => (data.length - 1 - i) % every === 0 && (
          <text key={+b.start} x={x(i)} y={H - 6} textAnchor={i === data.length - 1 ? 'end' : i === 0 ? 'start' : 'middle'} {...text}>
            {label(b.start, range)}
          </text>
        ))}
        <path d={`${line}V${y(0)}H${x(0)}Z`} fill={`url(#${gradient})`} />
        <path d={line} {...LINE} strokeWidth={big ? 4 : 2.5} stroke="var(--primary)" />
        {active && (
          <>
            <line x1={x(chosen!)} x2={x(chosen!)} y1={y(active.count)} y2={y(0)} stroke="var(--primary)" strokeDasharray="5 5" strokeWidth="1.5" />
            <circle cx={x(chosen!)} cy={y(active.count)} r={big ? 11 : 7.5} fill="var(--primary)" stroke="#fff" strokeWidth={big ? 4 : 3} />
          </>
        )}
      </>
    );
  }
}
