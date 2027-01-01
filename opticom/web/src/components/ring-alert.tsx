import { BellRing } from 'lucide-react';
import { useAction, useSay } from '@/components/say';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { api, openDoor, type Ring } from '@/lib/api';

export function RingAlert({ ring, poll }: { ring: Ring; poll: () => Promise<void> }) {
  const say = useSay();
  const [busy, run] = useAction();
  return (
    <Card role="alert" className="animate-in gap-5 bg-primary p-6 text-white ring-primary fade-in-0 zoom-in-95">
      <div className="flex items-center gap-4">
        <BellRing aria-hidden className="size-9 shrink-0 animate-pulse" />
        <div className="min-w-0">
          <h2 className="text-xl font-semibold tracking-tight">Somebody is at the door</h2>
          <p className="truncate text-base">{ring.deviceName || ring.deviceId}</p>
        </div>
      </div>
      <div className="grid grid-cols-[2fr_1fr] gap-3">
        <Button
          size="lg" disabled={busy} className="bg-white text-primary hover:bg-white/90"
          onClick={() => run(async () => {
            await api('POST', `/api/calls/${ring.id}/answer`);
            say('Opening the door...');
            await openDoor(ring.deviceId).finally(poll);
            say('The door is open');
          })}
        >
          Open the door
        </Button>
        <Button
          size="lg" disabled={busy} className="bg-[#0049b8] px-4 text-white hover:bg-[#003f9f]"
          onClick={() => run(async () => {
            await api('POST', `/api/calls/${ring.id}/reject`);
            await poll();
            say('Call rejected');
          })}
        >
          Reject
        </Button>
      </div>
    </Card>
  );
}
