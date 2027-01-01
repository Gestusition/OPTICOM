import { BellRing, KeyRound, LogOut, UserRound } from 'lucide-react';
import { useState } from 'react';
import { Field, valuesOf } from '@/components/field';
import { useAction, useSay } from '@/components/say';
import { Section } from '@/components/section';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { chime, setWants, wants } from '@/lib/alert';
import { changePassword, type Me, signOut } from '@/lib/api';

export function Account({ me }: { me: Me }) {
  return (
    <div className="grid items-start gap-5 md:grid-cols-2">
      <div className="grid gap-5">
        <Section title={me.fullName || me.username} icon={UserRound}>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 [&_dt]:text-muted-foreground">
            <dt>Username</dt><dd>{me.username}</dd>
            {me.apartmentNumber && <><dt>Apartment</dt><dd>{me.apartmentNumber}</dd></>}
            {me.block && <><dt>Block</dt><dd>{me.block}</dd></>}
            <dt>Role</dt><dd>{me.role === 'ADMIN' ? 'Administrator' : 'Resident'}</dd>
          </dl>
          <Button variant="secondary" onClick={() => { location.hash = ''; signOut(); }}><LogOut aria-hidden /> Sign out</Button>
        </Section>
        <Alerts />
      </div>
      <Password me={me} />
    </div>
  );
}

function Alerts() {
  const say = useSay();
  const possible = 'Notification' in window;
  const [sound, setSound] = useState(() => wants('sound'));
  const [note, setNote] = useState(() => wants('notification') && possible && Notification.permission === 'granted');

  async function changeNote(on: boolean) {
    if (on && await Notification.requestPermission() !== 'granted') {
      say('Your browser does not allow notifications for this page', true);
      return;
    }
    setWants('notification', on);
    setNote(on);
  }

  return (
    <Section title="When somebody rings" icon={BellRing} text="The page has to stay open, but it may be in the background. Click it once after opening it, or the browser keeps it silent.">
      <Label className="justify-between">
        Play a sound
        <Switch checked={sound} onCheckedChange={on => { setWants('sound', on); setSound(on); if (on) chime(); }} />
      </Label>
      {possible && (
        <Label className="justify-between">
          Show a notification
          <Switch checked={note} onCheckedChange={on => void changeNote(on)} />
        </Label>
      )}
    </Section>
  );
}

function Password({ me }: { me: Me }) {
  const say = useSay();
  const [busy, run] = useAction();
  return (
    <Section title="Change your password" icon={KeyRound} text="You stay signed in here. All your other devices have to sign in again.">
      <form
        className="grid gap-4"
        onSubmit={e => {
          e.preventDefault();
          const form = e.currentTarget;
          const { oldPassword, newPassword, again } = valuesOf(form);
          void run(async () => {
            if (newPassword !== again) throw new Error('The new passwords are not the same');
            await changePassword(oldPassword, newPassword);
            form.reset();
            say('Your password was changed');
          });
        }}
      >
        <input type="hidden" name="username" autoComplete="username" value={me.username} readOnly />
        <Field label="Old password" name="oldPassword" type="password" autoComplete="current-password" required />
        <Field label="New password (12 characters or more)" name="newPassword" type="password" minLength={12} autoComplete="new-password" required />
        <Field label="New password again" name="again" type="password" minLength={12} autoComplete="new-password" required />
        <Button type="submit" disabled={busy}>Change password</Button>
      </form>
    </Section>
  );
}
