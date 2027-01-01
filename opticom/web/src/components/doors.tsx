import { cn } from 'cn';
import { DoorClosed } from 'lucide-react';
import { useAction, useSay } from '@/components/say';
import { Empty, Row, Section } from '@/components/section';
import { Button } from '@/components/ui/button';
import { type Door, openDoor } from '@/lib/api';

export function Doors({ doors }: { doors?: Door[] }) {
  return (
    <Section title="Doors" icon={DoorClosed}>
      {!doors ? <Empty>Loading...</Empty> : !doors.length ? <Empty>No door panels yet.</Empty> : (
        <ul id="doors">{doors.map(door => <DoorRow key={door.deviceId} door={door} />)}</ul>
      )}
    </Section>
  );
}

function DoorRow({ door }: { door: Door }) {
  const say = useSay();
  const [busy, run] = useAction();
  const name = door.name || door.deviceId;
  const color = door.stuck ? 'bg-destructive' : door.online ? 'bg-good' : 'bg-[#a3adc9]';
  return (
    <Row
      title={name}
      detail={door.stuck
        ? <b className="text-destructive">The door may be stuck open!</b>
        : door.online ? 'Online' : 'Offline'}
      start={(
        <span aria-hidden className="relative grid size-9 place-items-center">
          <span className={cn('absolute inset-0 rounded-full opacity-15', color)} />
          <span className={cn('size-4 rounded-full ring-3 ring-white', color)} />
        </span>
      )}
      end={(
        <Button
          disabled={!door.online || busy} aria-label={`Open ${name}`}
          onClick={() => run(async () => {
            say('Opening the door...');
            await openDoor(door.deviceId);
            say('The door is open');
          })}
        >
          {busy ? 'Opening...' : 'Open'}
        </Button>
      )}
    />
  );
}
