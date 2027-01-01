import { useCallback, useEffect, useRef, useState } from 'react';
import { chime, notify } from './alert';
import {
  type Alarm, type Announcement, api, type Call, type Contact, type Door, type Live, type Me, type Ring,
} from './api';

/** Everything that the page shows about the building, kept up to date. */
export function useBuilding(me: Me, say: (text: string, bad?: boolean) => void) {
  const [doors, setDoors] = useState<Door[]>();
  const [calls, setCalls] = useState<Call[]>();
  const [announcements, setAnnouncements] = useState<Announcement[]>();
  const [contacts, setContacts] = useState<Contact[]>([]);
  const [ring, setRing] = useState<Ring>();
  const [alarms, setAlarms] = useState<Alarm[]>([]);

  const loadDoors = useCallback(async () => setDoors(await api('GET', '/api/devices')), []);
  const loadCalls = useCallback(async () => setCalls(await api('GET', `/api/users/${me.id}/calls?limit=100`)), [me.id]);
  const loadAnnouncements = useCallback(
    async () => setAnnouncements(await api('GET', `/api/buildings/${me.buildingId}/announcements`)), [me.buildingId]);
  const loadContacts = useCallback(
    async () => setContacts(await api('GET', `/api/buildings/${me.buildingId}/contacts`)), [me.buildingId]);

  const last = useRef<string>(undefined);
  const offline = useRef(false);
  const poll = useCallback(async () => {
    try {
      const live = await api<Live>('GET', '/api/live');
      const next = live.ringing[0];
      if (next?.id !== last.current) loadCalls().catch(() => {});
      last.current = next?.id;
      setRing(old => (old?.id === next?.id ? old : next));
      setAlarms(live.alarms);
      if (offline.current) say('');
      offline.current = false;
    } catch (e) {
      offline.current = true;
      say((e as Error).message, true);
    }
  }, [loadCalls, say]);

  useEffect(() => {
    // Each list on its own, so that a problem with one of them never hides a ring.
    const lists = { loadDoors, loadCalls, loadAnnouncements, loadContacts };
    const missing = new Set(Object.values(lists));
    const loadMissing = () => missing.forEach(load => load().then(() => missing.delete(load), () => {}));
    let busy = false;
    let count = 0;
    async function tick() {
      if (busy) return;
      busy = true;
      if (count > 0) loadMissing();
      if (count > 0 && count % 5 === 0) loadDoors().catch(() => {});
      if (count > 0 && count % 30 === 0) loadAnnouncements().catch(() => {});
      count++;
      await poll();
      busy = false;
    }
    loadMissing();
    void tick();
    const clock = new Worker(new URL('./tick.ts', import.meta.url), { type: 'module' });
    clock.onmessage = () => void tick();
    return () => clock.terminate();
  }, [poll, loadDoors, loadCalls, loadAnnouncements, loadContacts]);

  const ringId = ring?.id;
  const ringDoor = ring?.deviceName || ring?.deviceId || '';
  useEffect(() => {
    document.title = ringId ? 'Somebody is at the door!' : 'Opticom';
    if (!ringId) return;
    navigator.vibrate?.([300, 150, 300]);
    chime();
    const again = setInterval(chime, 4000);
    const note = notify(ringDoor);
    return () => {
      clearInterval(again);
      note?.close();
      document.title = 'Opticom';
    };
  }, [ringId, ringDoor]);

  return { doors, calls, announcements, contacts, ring, alarms, poll, loadDoors, loadAnnouncements };
}

export type Building = ReturnType<typeof useBuilding>;

