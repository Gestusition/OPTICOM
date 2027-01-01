import { createContext, useCallback, useContext, useState } from 'react';

export const SayContext = createContext<(text: string, bad?: boolean) => void>(() => {});

/** Shows one line to the person, good news or bad. */
export const useSay = () => useContext(SayContext);

/** Runs an action, tells what went wrong, and says whether it is still running. */
export function useAction() {
  const say = useSay();
  const [busy, setBusy] = useState(false);
  const run = useCallback(async (action: () => Promise<unknown>) => {
    setBusy(true);
    try {
      await action();
    } catch (e) {
      say((e as Error).message, true);
    } finally {
      setBusy(false);
    }
  }, [say]);
  return [busy, run] as const;
}
