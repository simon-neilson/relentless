import { useEffect, useState } from 'react';

/**
 * A line that says what's happening when a page's first load is slow (NFR-UX-04). After a quiet
 * spell the server and the database are both asleep, so the first load can take several seconds:
 * rather than an empty page, it says it's waking the server, and later that it's still on it.
 * Nothing shows for a quick load.
 */
export function SlowLoadNote({ wakingMs = 2000, stillMs = 8000 }: { wakingMs?: number; stillMs?: number }) {
  const [stage, setStage] = useState<'quiet' | 'waking' | 'still'>('quiet');
  useEffect(() => {
    const waking = window.setTimeout(() => setStage('waking'), wakingMs);
    const still = window.setTimeout(() => setStage('still'), stillMs);
    return () => {
      window.clearTimeout(waking);
      window.clearTimeout(still);
    };
  }, [wakingMs, stillMs]);
  if (stage === 'quiet') return null;
  return (
    <p className="muted" role="status">
      {stage === 'waking'
        ? 'Waking up the server. This takes a few seconds after a quiet spell.'
        : 'Still loading your day. Nearly there.'}
    </p>
  );
}
