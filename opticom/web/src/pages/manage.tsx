import { Copy, DoorClosed, UserPlus, UsersRound } from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { Confirm } from '@/components/confirm';
import { Field, valuesOf } from '@/components/field';
import { useAction, useSay } from '@/components/say';
import { Empty, Row, Section } from '@/components/section';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { api, type Me, type Person } from '@/lib/api';
import type { Building } from '@/lib/use-building';

export function Manage({ me, building }: { me: Me; building: Building }) {
  const say = useSay();
  const [people, setPeople] = useState<Person[]>();
  const load = useCallback(
    () => api<Person[]>('GET', '/api/users').then(setPeople, e => say(e.message, true)), [say]);
  useEffect(() => void load(), [load]);
  return (
    <div className="grid items-start gap-5 md:grid-cols-2">
      <People me={me} people={people} load={load} />
      <div className="grid gap-5">
        <AddPerson load={load} />
        <Panels building={building} />
      </div>
    </div>
  );
}

function People({ me, people, load }: { me: Me; people?: Person[]; load: () => Promise<void> }) {
  const [search, setSearch] = useState('');
  const text = search.trim().toLowerCase();
  const found = people?.filter(p =>
    [p.username, p.fullName, p.apartmentNumber].some(value => value?.toLowerCase().includes(text)));
  return (
    <Section title="People" icon={UsersRound}>
      <Input type="search" aria-label="Search people" placeholder="Name or apartment" value={search} onChange={e => setSearch(e.target.value)} />
      {!found ? <Empty>Loading...</Empty> : !found.length ? <Empty>Nobody found.</Empty> : (
        <ul id="people">{found.map(p => <PersonRow key={p.id} person={p} self={p.id === me.id} load={load} />)}</ul>
      )}
    </Section>
  );
}

function PersonRow({ person, self, load }: { person: Person; self: boolean; load: () => Promise<void> }) {
  const say = useSay();
  const [busy, run] = useAction();
  const [editing, setEditing] = useState(false);
  const admin = person.role === 'ADMIN';
  const change = (values: object, done: string) => run(async () => {
    await api('PUT', `/api/users/${person.id}`, values);
    await load();
    setEditing(false);
    say(done);
  });
  return (
    <li className="border-t py-3.5 first:border-t-0 first:pt-0 last:pb-0">
      <ul>
        <Row
          className="border-0 p-0"
          title={person.fullName || person.username}
          detail={`${person.username}${person.apartmentNumber ? `, apartment ${person.apartmentNumber}` : ''}`}
          end={(
            <>
              {person.disabled ? <Badge variant="destructive">No access</Badge> : admin && <Badge variant="secondary">Administrator</Badge>}
              <Button
                variant="secondary" size="sm" aria-expanded={editing} aria-label={`${editing ? 'Close' : 'Change'} ${person.username}`}
                onClick={() => setEditing(!editing)}
              >
                {editing ? 'Close' : 'Change'}
              </Button>
            </>
          )}
        />
      </ul>
      {editing && (
        <div className="mt-3 grid gap-4 rounded-2xl bg-muted p-4">
          <form
            className="grid gap-3"
            onSubmit={e => { e.preventDefault(); void change(valuesOf(e.currentTarget), `Changed ${person.username}`); }}
          >
            <Field label="Full name" name="fullName" defaultValue={person.fullName} maxLength={200} />
            <Field label="Apartment" name="apartmentNumber" defaultValue={person.apartmentNumber} maxLength={20} required />
            <Field label="New password (empty: no change)" name="password" type="password" minLength={12} autoComplete="new-password" />
            <Button type="submit" size="sm" disabled={busy}>Save</Button>
          </form>
          {!self && (
            <div className="flex flex-wrap gap-2 border-t pt-4">
              {person.disabled
                ? <Button size="sm" disabled={busy} onClick={() => change({ disabled: false }, `${person.username} has access again`)}>Give access back</Button>
                : (
                  <Confirm
                    danger title={`Take access away from ${person.username}?`}
                    text="Every session of this person ends at once, and the apartment does not ring for them."
                    yes="Take access away" trigger={<Button variant="destructive" size="sm" disabled={busy}>Take access away</Button>}
                    onYes={() => void change({ disabled: true }, `${person.username} has no access any more`)}
                  />
                )}
              <Confirm
                title={admin ? `Make ${person.username} a resident?` : `Make ${person.username} an administrator?`}
                text={admin ? 'This person can no longer manage people and panels.' : 'This person can then manage people and panels, and see who opened which door.'}
                yes="Yes" trigger={<Button variant="outline" size="sm" disabled={busy}>{admin ? 'Make a resident' : 'Make an administrator'}</Button>}
                onYes={() => void change({ role: admin ? 'RESIDENT' : 'ADMIN' }, `Changed ${person.username}`)}
              />
            </div>
          )}
        </div>
      )}
    </li>
  );
}

function AddPerson({ load }: { load: () => Promise<void> }) {
  const say = useSay();
  const [busy, run] = useAction();
  return (
    <Section title="Add a resident" icon={UserPlus}>
      <form
        id="add-user" className="grid gap-4"
        onSubmit={e => {
          e.preventDefault();
          const form = e.currentTarget;
          const values = valuesOf(form);
          void run(async () => {
            await api('POST', '/api/users', values);
            form.reset();
            await load();
            say(`Added ${values.username}`);
          });
        }}
      >
        <Field label="Username" name="username" maxLength={100} autoComplete="off" required />
        <Field label="Password (12 characters or more)" name="password" type="password" minLength={12} autoComplete="new-password" required />
        <Field label="Full name" name="fullName" maxLength={200} />
        <Field label="Apartment" name="apartmentNumber" maxLength={20} required />
        <Button type="submit" disabled={busy}>Add</Button>
      </form>
    </Section>
  );
}

function Panels({ building }: { building: Building }) {
  const say = useSay();
  const [busy, run] = useAction();
  const [created, setCreated] = useState<{ deviceId: string; token: string }>();
  return (
    <Section title="Door panels" icon={DoorClosed}>
      {created && (
        <div id="device-token" className="grid gap-2 rounded-2xl bg-muted p-4">
          <p>Token of <b>{created.deviceId}</b>. It is shown only now, so copy it to the panel.</p>
          <div className="flex items-center gap-2">
            <code className="min-w-0 grow rounded-lg bg-popover px-3 py-2 text-[0.8rem] break-all">{created.token}</code>
            <Button
              variant="secondary" size="icon" aria-label="Copy the token"
              onClick={() => run(async () => { await navigator.clipboard.writeText(created.token); say('Copied'); })}
            >
              <Copy aria-hidden />
            </Button>
          </div>
        </div>
      )}
      {building.doors && building.doors.length > 0 && (
        <ul>
          {building.doors.map(d => (
            <Row
              key={d.deviceId} title={d.name || d.deviceId} detail={`${d.deviceId}, ${d.online ? 'online' : 'offline'}`}
              end={(
                <Confirm
                  danger title={`New token for ${d.name || d.deviceId}?`}
                  text="The old token stops working at once. The door cannot be opened until the panel has the new one."
                  yes="Make a new token" trigger={<Button variant="secondary" size="sm" disabled={busy} aria-label={`New token for ${d.name || d.deviceId}`}>New token</Button>}
                  onYes={() => void run(async () => {
                    setCreated(await api('POST', `/api/devices/${encodeURIComponent(d.deviceId)}/token`));
                    await building.loadDoors();
                  })}
                />
              )}
            />
          ))}
        </ul>
      )}
      <form
        id="add-device" className="grid gap-4 border-t pt-5"
        onSubmit={e => {
          e.preventDefault();
          const form = e.currentTarget;
          const values = valuesOf(form);
          void run(async () => {
            setCreated(await api('POST', '/api/devices', values));
            form.reset();
            await building.loadDoors();
            say(`Added ${values.deviceId}`);
          });
        }}
      >
        <h3 className="font-semibold">Add a door panel</h3>
        <Field label="Device ID" name="deviceId" pattern="[A-Za-z0-9_\-]{3,64}" title="3 to 64 letters, digits, - or _" required />
        <Field label="Name" name="name" maxLength={100} />
        <Button type="submit" disabled={busy}>Add</Button>
      </form>
    </Section>
  );
}
