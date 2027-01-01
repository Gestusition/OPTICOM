import { Field, valuesOf } from '@/components/field';
import { useAction } from '@/components/say';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { signIn } from '@/lib/api';

export function SignIn({ onDone }: { onDone: () => void }) {
  const [busy, run] = useAction();
  return (
    <main className="mx-auto grid min-h-svh w-full max-w-sm content-center gap-7 p-4">
      <div className="flex items-center justify-center gap-3">
        <img src="/logo.svg" alt="" className="size-12" />
        <span className="text-3xl font-semibold tracking-tight">Opticom</span>
      </div>
      <Card className="p-6">
        <form
          className="grid gap-5"
          onSubmit={e => {
            e.preventDefault();
            const { username, password } = valuesOf(e.currentTarget);
            void run(async () => { await signIn(username, password); onDone(); });
          }}
        >
          <h1 className="text-xl font-semibold tracking-tight">Sign in</h1>
          <Field label="Username" name="username" autoComplete="username" required />
          <Field label="Password" name="password" type="password" autoComplete="current-password" required />
          <Button type="submit" size="lg" disabled={busy}>Sign in</Button>
        </form>
      </Card>
    </main>
  );
}
