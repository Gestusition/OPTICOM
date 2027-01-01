import { cn } from 'cn';
import { ChevronRight, LifeBuoy, Phone } from 'lucide-react';
import type { ReactNode } from 'react';
import { Sparkline } from '@/components/charts';
import { Confirm } from '@/components/confirm';
import { Doors } from '@/components/doors';
import { RingsSection } from '@/components/rings-section';
import { useAction, useSay } from '@/components/say';
import { Row, Section } from '@/components/section';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { api, type Me } from '@/lib/api';
import { buckets } from '@/lib/stats';
import type { Building } from '@/lib/use-building';

export function Overview({ me, building }: { me: Me; building: Building }) {
  const { doors, calls } = building;
  const week = calls && buckets(calls.map(c => c.startedAt), '7d').map(b => b.count);
  const missed = calls && buckets(calls.filter(c => c.status === 'MISSED').map(c => c.startedAt), '7d').map(b => b.count);
  const sum = (counts?: number[]) => counts ? counts.reduce((a, b) => a + b, 0) : '-';
  return (
    <>
      <div className="grid grid-cols-3 gap-3 sm:gap-5">
        <Stat value={doors ? `${doors.filter(d => d.online).length}/${doors.length}` : '-'} label="Doors online">
          <div className="flex h-10 flex-wrap content-center gap-1.5">
            {doors?.slice(0, 12).map(d => (
              <span key={d.deviceId} className={cn('size-3 rounded-full ring-2 ring-white', d.online ? 'bg-good' : 'bg-[#a3adc9]')} />
            ))}
          </div>
        </Stat>
        <Stat value={sum(week)} label="Rings, 7 days" href="#activity">
          {week && <Sparkline counts={week} color="var(--primary)" />}
        </Stat>
        <Stat value={sum(missed)} label="Missed, 7 days" href="#activity">
          {missed && <Sparkline counts={missed} color="var(--warning)" />}
        </Stat>
      </div>
      <div className="grid items-start gap-5 md:grid-cols-2">
        <Doors doors={doors} />
        <Help me={me} building={building} />
      </div>
      <RingsSection calls={calls} />
    </>
  );
}

function Stat({ value, label, href, children }: { value: ReactNode; label: string; href?: string; children: ReactNode }) {
  const card = (
    <Card className="h-full justify-between gap-2 p-3.5 sm:p-5">
      <div>
        <div className="flex items-start justify-between">
          <span className="text-2xl font-semibold tracking-tight tabular-nums sm:text-3xl">{value}</span>
          {href && <ChevronRight aria-hidden className="mt-1.5 -mr-1 size-5 text-muted-foreground" />}
        </div>
        <div className="text-xs leading-snug text-muted-foreground sm:text-sm">{label}</div>
      </div>
      {children}
    </Card>
  );
  return href
    ? <a href={href} className="rounded-xl outline-none focus-visible:ring-3 focus-visible:ring-ring/50">{card}</a>
    : card;
}

function Help({ me, building }: { me: Me; building: Building }) {
  const say = useSay();
  const [busy, run] = useAction();
  return (
    <Section
      title="Help" icon={LifeBuoy}
      text="Your alert reaches only administrators who have this page open. If a life is in danger, call 112 first."
    >
      {building.contacts.length > 0 && (
        <ul>
          {building.contacts.map(c => (
            <Row
              key={c.id} title={c.displayName || c.role} detail={c.phoneNumber}
              end={c.phoneNumber && (
                <Button
                  variant="secondary" size="icon" aria-label={`Call ${c.displayName || c.role}`} nativeButton={false}
                  render={<a href={`tel:${c.phoneNumber}`}><Phone aria-hidden /></a>}
                />
              )}
            />
          ))}
        </ul>
      )}
      <Confirm
        danger title="Report an emergency?" text="Administrators who have the page open will see your name and apartment."
        yes="Send the alert" trigger={<Button variant="destructive" disabled={busy}>Alert the administrator</Button>}
        onYes={() => run(async () => {
          const { notified } = await api<{ notified: number }>('POST', `/api/buildings/${me.buildingId}/panic`, {});
          if (!notified) throw new Error('Recorded, but nobody can see it right now. Call security or 112.');
          say(`Administrators who see it now: ${notified}`);
        })}
      />
    </Section>
  );
}
