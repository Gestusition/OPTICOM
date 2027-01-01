import { ChartNoAxesColumn } from 'lucide-react';
import { useState } from 'react';
import { RingChart } from '@/components/charts';
import { Empty, Section } from '@/components/section';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import type { Call } from '@/lib/api';
import { buckets, type Range } from '@/lib/stats';

export function RingsSection({ calls, className }: { calls?: Call[]; className?: string }) {
  const [range, setRange] = useState<Range>('7d');
  const data = calls && buckets(calls.map(c => c.startedAt), range);
  // The server gives the last 100 calls.
  const cut = data && calls.length === 100 && new Date(calls[99].startedAt) > data[0].start;
  return (
    <Section
      title="Rings" icon={ChartNoAxesColumn} className={className}
      action={(
        <NativeSelect aria-label="Time" value={range} onChange={e => setRange(e.target.value as Range)}>
          <NativeSelectOption value="24h">Last 24 hours</NativeSelectOption>
          <NativeSelectOption value="7d">Last 7 days</NativeSelectOption>
          <NativeSelectOption value="30d">Last 30 days</NativeSelectOption>
        </NativeSelect>
      )}
    >
      {data ? <RingChart key={range} data={data} range={range} /> : <Empty>Loading...</Empty>}
      {cut && <Empty>Only the last 100 rings are counted.</Empty>}
    </Section>
  );
}
