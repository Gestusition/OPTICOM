import { cn } from 'cn';
import { Bell, ChartNoAxesColumn, House, type LucideIcon, UserRound, UsersRound } from 'lucide-react';
import { useEffect, useState } from 'react';
import { RingAlert } from '@/components/ring-alert';
import { useSay } from '@/components/say';
import { Card } from '@/components/ui/card';
import type { Me } from '@/lib/api';
import { when } from '@/lib/time';
import { useBuilding } from '@/lib/use-building';
import { Account } from './account';
import { Activity } from './activity';
import { Announcements } from './announcements';
import { Manage } from './manage';
import { Overview } from './overview';

export type Tab = 'home' | 'activity' | 'announcements' | 'manage' | 'account';
const TABS: { id: Tab; label: string; icon: LucideIcon; admin?: boolean }[] = [
  { id: 'home', label: 'Home', icon: House },
  { id: 'activity', label: 'Activity', icon: ChartNoAxesColumn },
  { id: 'announcements', label: 'Announcements', icon: Bell },
  { id: 'manage', label: 'Manage', icon: UsersRound, admin: true },
  { id: 'account', label: 'Account', icon: UserRound },
];

function useTab(admin: boolean) {
  const read = () => TABS.find(t => `#${t.id}` === location.hash && (!t.admin || admin))?.id ?? 'home';
  const [tab, setTab] = useState<Tab>(read);
  useEffect(() => {
    const change = () => { setTab(read()); scrollTo(0, 0); };
    addEventListener('hashchange', change);
    return () => removeEventListener('hashchange', change);
  });
  return tab;
}

export function Home({ me }: { me: Me }) {
  const say = useSay();
  const building = useBuilding(me, say);
  const admin = me.role === 'ADMIN';
  const tab = useTab(admin);
  return (
    <div className="mx-auto max-w-5xl px-4 pt-[max(1.25rem,env(safe-area-inset-top))] pb-32 md:pb-12">
      <header className="mb-6 flex flex-wrap items-center gap-x-6 gap-y-4 px-1">
        <div className="flex min-w-0 grow items-center gap-3">
          <img src="/logo.svg" alt="Opticom" className="size-12 shrink-0" />
          <div className="min-w-0">
            <h1 className="truncate text-2xl font-semibold tracking-tight">{me.buildingName}</h1>
            <p className="truncate text-muted-foreground">
              {me.fullName || me.username}{me.apartmentNumber && `, apartment ${me.apartmentNumber}`}
            </p>
          </div>
        </div>
        <nav
          aria-label="Pages"
          className="z-30 flex rounded-[1.9rem] bg-popover/90 p-1.5 shadow-card ring-1 ring-white/80 backdrop-blur-xl max-md:fixed max-md:inset-x-3 max-md:bottom-[max(0.75rem,env(safe-area-inset-bottom))]"
        >
          {TABS.filter(t => !t.admin || admin).map(({ id, label, icon: Icon }) => (
            <a
              key={id} href={`#${id}`} aria-current={tab === id ? 'page' : undefined} aria-label={label} title={label}
              className={cn(
                'relative grid h-14 flex-1 place-items-center rounded-[1.5rem] text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50 md:h-11 md:w-16 md:flex-none',
                'after:absolute after:bottom-1 after:h-1 after:w-9 after:rounded-full md:after:bottom-0.5',
                tab === id && 'text-primary after:bg-primary hover:text-primary')}
            >
              <Icon aria-hidden className={cn('size-6 md:size-5', tab === id && id === 'home' && 'fill-primary/15')} strokeWidth={2.2} />
            </a>
          ))}
        </nav>
      </header>

      <main className="grid gap-5">
        {building.ring && <RingAlert key={building.ring.id} ring={building.ring} poll={building.poll} />}
        {building.alarms.length > 0 && (
          <Card id="alarms" role="alert" className="gap-2 bg-destructive p-5 text-white ring-destructive">
            <h2 className="text-lg font-semibold">Emergency</h2>
            <ul className="grid gap-1">
              {building.alarms.map(a => (
                <li key={a.id}>
                  <b>Apartment {a.apartmentNumber || '?'} ({a.username})</b>
                  {[a.location, when(a.createdAt)].filter(Boolean).map(text => `, ${text}`)}
                </li>
              ))}
            </ul>
          </Card>
        )}
        {tab === 'home' && <Overview me={me} building={building} />}
        {tab === 'activity' && <Activity me={me} building={building} />}
        {tab === 'announcements' && <Announcements me={me} building={building} />}
        {tab === 'manage' && <Manage me={me} building={building} />}
        {tab === 'account' && <Account me={me} />}
      </main>
    </div>
  );
}
