import { cn } from 'cn';
import type { LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';
import { Card } from '@/components/ui/card';

type Props = {
  title: string; icon?: LucideIcon; action?: ReactNode; text?: string; className?: string; children: ReactNode;
};

/** A card with a heading, the building block of every page. */
export function Section({ title, icon: Icon, action, text, className, children }: Props) {
  return (
    <section aria-label={title} className={className}>
      <Card className="h-full gap-4 p-5 sm:p-6">
        <div className="flex min-h-10 flex-wrap items-center gap-x-3 gap-y-2">
          {Icon && <Icon aria-hidden className="size-5 shrink-0 text-primary" strokeWidth={2.4} />}
          <h2 className="grow text-lg font-semibold tracking-tight">{title}</h2>
          {action}
        </div>
        {text && <p className="-mt-3 max-w-prose text-muted-foreground">{text}</p>}
        {children}
      </Card>
    </section>
  );
}

type RowProps = { title: ReactNode; detail?: ReactNode; start?: ReactNode; end?: ReactNode; className?: string };

export function Row({ title, detail, start, end, className }: RowProps) {
  return (
    <li className={cn('flex flex-wrap items-center gap-x-3 gap-y-2 border-t py-3.5 first:border-t-0 first:pt-0 last:pb-0', className)}>
      {start}
      <div className="min-w-0 flex-[1_1_9rem] [overflow-wrap:anywhere]">
        <div className="font-medium">{title}</div>
        {detail && <div className="text-[0.82rem] text-muted-foreground">{detail}</div>}
      </div>
      {end}
    </li>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="text-muted-foreground">{children}</p>;
}
