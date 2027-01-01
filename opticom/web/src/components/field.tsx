import type { ComponentProps } from 'react';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';

type Props = ComponentProps<'input'> & { label: string; long?: boolean };

export function Field({ label, long, ...props }: Props) {
  return (
    <Label className="flex-col items-start gap-1.5 text-[0.82rem]">
      {label}
      {long ? <Textarea name={props.name} rows={3} /> : <Input {...props} />}
    </Label>
  );
}

/** The filled in fields of a form, without the empty ones. */
export function valuesOf(form: HTMLFormElement): Record<string, string> {
  return Object.fromEntries(
    [...new FormData(form)].filter((entry): entry is [string, string] => typeof entry[1] === 'string' && entry[1] !== ''));
}
