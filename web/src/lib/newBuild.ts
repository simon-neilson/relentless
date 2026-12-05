// After a deploy, a page that was already open asks for code files that the new build no longer
// has, so a screen it hadn't opened yet fails to load until the page is reloaded. This reloads it
// once, to pick up the new build, and never twice in a row, so a real outage can't loop.

const KEY = 'relentless.reloadedForNewBuild';
const QUIET_MS = 30_000;

/** Whether an error is a code file that couldn't be fetched, as after a deploy. */
export function isMissingCode(error: unknown): boolean {
  const message = error instanceof Error ? error.message : String(error ?? '');
  return /dynamically imported module|Importing a module script failed|Unable to preload|Loading (CSS )?chunk/i.test(
    message,
  );
}

/**
 * Reloads the page for the new build, unless it did so in the last half minute. Returns whether it
 * reloaded. Keeps only the time of the reload in session storage: nothing about anyone's health.
 */
export function reloadForNewBuild(
  now: number = Date.now(),
  storage: Pick<Storage, 'getItem' | 'setItem'> | undefined = globalThis.sessionStorage,
  reload: () => void = () => window.location.reload(),
): boolean {
  try {
    const last = Number(storage?.getItem(KEY) ?? 0);
    if (now - last < QUIET_MS) return false;
    storage?.setItem(KEY, String(now));
  } catch {
    return false;
  }
  reload();
  return true;
}
