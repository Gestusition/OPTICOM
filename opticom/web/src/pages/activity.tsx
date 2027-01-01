import { DoorOpen, PhoneCall } from 'lucide-react';
import { useEffect, useState } from 'react';
import { RingsSection } from '@/components/rings-section';
import { useSay } from '@/components/say';
import { Empty, Row, Section } from '@/components/section';
import { Badge } from '@/components/ui/badge';
import { api, type LogEntry, type Me } from '@/lib/api';
import { when } from '@/lib/time';
import type { Building } from '@/lib/use-building';

const CALL: Record<string, string> = {
  INITIATED: 'Ringing', ANSWERED: 'Answered', REJECTED: 'Rejected', MISSED: 'Missed',
};
const DOOR: Record<string, string> = {
  SENT: 'Asked', OPENING: 'No answer', OPENED: 'Opened', FAILED: 'Failed', EXPIRED: 'Too late', OFFLINE: 'Offline',
  UNKNOWN: 'Unknown',
};

export function Activity({ me, building }: { me: Me; building: Building }) {
  const { calls, doors } = building;
  const name = (id: string) => doors?.find(d => d.deviceId === id)?.name || id;
  return (
    <>
      <RingsSection calls={calls} />
      <div className="grid items-start gap-5 md:grid-cols-2">
        <Section title="Recent calls" icon={PhoneCall}>
          {!calls ? <Empty>Loading...</Empty> : !calls.length ? <Empty>No calls.</Empty> : (
            <ul id="calls">
              {calls.slice(0, 15).map(c => (
                <Row
                  key={c.id} title={name(c.deviceId)} detail={when(c.startedAt)}
                  end={<Result text={CALL[c.status] ?? c.status} good={c.status === 'ANSWERED'} bad={c.status === 'MISSED'} />}
                />
              ))}
            </ul>
          )}
        </Section>
        {me.role === 'ADMIN' && <DoorLog me={me} />}
      </div>
    </>
  );
}

function DoorLog({ me }: { me: Me }) {
  const say = useSay();
  const [log, setLog] = useState<LogEntry[]>();
  useEffect(() => {
    api<LogEntry[]>('GET', `/api/buildings/${me.buildingId}/door-log`).then(setLog, e => say(e.message, true));
  }, [me.buildingId, say]);
  return (
    <Section title="Door log" icon={DoorOpen} text="Who asked for a door of the building. Only administrators see this.">
      {!log ? <Empty>Loading...</Empty> : !log.length ? <Empty>Nobody opened a door yet.</Empty> : (
        <ul id="door-log">
          {log.map(l => (
            <Row
              key={l.id} title={l.deviceName}
              detail={`${l.username ?? 'Unknown'}${l.apartmentNumber ? `, apartment ${l.apartmentNumber}` : ''}, ${when(l.time)}`}
              end={<Result text={DOOR[l.result] ?? l.result} good={l.result === 'OPENED'} bad={l.result === 'FAILED'} />}
            />
          ))}
        </ul>
      )}
    </Section>
  );
}

function Result({ text, good, bad }: { text: string; good: boolean; bad: boolean }) {
  return (
    <Badge variant="secondary" className="h-7 gap-1.5 px-3">
      <span aria-hidden className={`size-2 rounded-full ${good ? 'bg-good' : bad ? 'bg-destructive' : 'bg-[#8f9abb]'}`} />
      {text}
    </Badge>
  );
}
