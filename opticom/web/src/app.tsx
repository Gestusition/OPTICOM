import { CircleAlert, CircleCheck, X } from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { SayContext } from '@/components/say';
import { api, hasSession, type Me, whenSessionEnds } from '@/lib/api';
import { Home } from '@/pages/home';
import { SignIn } from '@/pages/sign-in';

type Message = { text: string; bad: boolean };

export function App() {
  const [me, setMe] = useState<Me>();
  const [waiting, setWaiting] = useState(hasSession);
  const [message, setMessage] = useState<Message>();
  const say = useCallback((text: string, bad = false) => setMessage(text ? { text, bad } : undefined), []);

  useEffect(() => whenSessionEnds(() => { setMe(undefined); setWaiting(false); }), []);

  useEffect(() => {
    if (!message || message.bad) return;
    const timer = setTimeout(() => setMessage(undefined), 6000);
    return () => clearTimeout(timer);
  }, [message]);

  // Opens the page with the kept session, and tries until the server answers.
  useEffect(() => {
    if (!waiting) return;
    let timer: ReturnType<typeof setTimeout>;
    let over = false;
    async function resume() {
      try {
        const answer = await api<Me>('GET', '/api/users/me');
        if (over) return;
        setMe(answer);
        setWaiting(false);
        say('');
      } catch (e) {
        if (over) return;
        say((e as Error).message, true);
        if (hasSession()) timer = setTimeout(resume, 3000);
      }
    }
    void resume();
    return () => { over = true; clearTimeout(timer); };
  }, [waiting, say]);

  return (
    <SayContext value={say}>
      <div role="status" className="pointer-events-none fixed inset-x-4 top-4 z-40 flex justify-center">
        {message && (
          <div className="pointer-events-auto flex max-w-lg animate-in items-center gap-2.5 rounded-full bg-popover py-2.5 pr-2.5 pl-4 font-medium shadow-card ring-1 ring-foreground/5 fade-in-0 slide-in-from-top-2">
            {message.bad
              ? <CircleAlert aria-hidden className="size-5 shrink-0 text-destructive" />
              : <CircleCheck aria-hidden className="size-5 shrink-0 text-good" />}
            <span className={message.bad ? 'text-destructive' : ''}>{message.text}</span>
            <button
              type="button" aria-label="Close message" onClick={() => say('')}
              className="grid size-7 shrink-0 place-items-center rounded-full text-muted-foreground hover:bg-muted"
            >
              <X aria-hidden className="size-4" />
            </button>
          </div>
        )}
      </div>
      {me ? <Home me={me} /> : waiting
        ? <p className="grid min-h-svh place-items-center text-muted-foreground">Connecting...</p>
        : <SignIn onDone={() => setWaiting(true)} />}
    </SayContext>
  );
}
