import { Bell, PenLine, Pin } from 'lucide-react';
import { Field, valuesOf } from '@/components/field';
import { useAction, useSay } from '@/components/say';
import { Empty, Row, Section } from '@/components/section';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { api, type Me } from '@/lib/api';
import { when } from '@/lib/time';
import type { Building } from '@/lib/use-building';

export function Announcements({ me, building }: { me: Me; building: Building }) {
  const { announcements } = building;
  return (
    <div className="grid items-start gap-5 md:grid-cols-2">
      <Section title="Announcements" icon={Bell} className={me.role === 'ADMIN' ? '' : 'md:col-span-2'}>
        {!announcements ? <Empty>Loading...</Empty> : !announcements.length ? <Empty>No announcements.</Empty> : (
          <ul id="announcements">
            {announcements.map(a => (
              <Row
                key={a.id} title={a.title}
                detail={<>{a.body && <p className="mt-0.5 mb-1 text-sm whitespace-pre-line text-foreground">{a.body}</p>}{when(a.createdAt)}</>}
                end={a.pinned && <Pin aria-label="Pinned" className="size-4 self-start text-primary" />}
              />
            ))}
          </ul>
        )}
      </Section>
      {me.role === 'ADMIN' && <Write me={me} building={building} />}
    </div>
  );
}

function Write({ me, building }: { me: Me; building: Building }) {
  const say = useSay();
  const [busy, run] = useAction();
  return (
    <Section title="Write an announcement" icon={PenLine}>
      <form
        id="add-announcement" className="grid gap-4"
        onSubmit={e => {
          e.preventDefault();
          const form = e.currentTarget;
          const { title, body, pinned } = valuesOf(form);
          void run(async () => {
            await api('POST', `/api/buildings/${me.buildingId}/announcements`, { title, body, pinned: pinned === 'on' });
            form.reset();
            await building.loadAnnouncements();
            say('Announcement published');
          });
        }}
      >
        <Field label="Title" name="title" maxLength={200} required />
        <Field label="Text" name="body" long />
        <Label className="justify-between">Keep at the top <Switch name="pinned" /></Label>
        <Button type="submit" disabled={busy}>Publish</Button>
      </form>
    </Section>
  );
}
