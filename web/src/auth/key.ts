// This page's copy of a Private account's key (SPEC FR-KEY-04, FR-KEY-06).
//
// The copy is what the X-Relentless-Key header carries: `<copy id>.<secret>`. It lives in this
// page's memory only, never in browser storage (FR-WEB-11), and is gone when the tab closes, the
// session ends or the idle lock signs out. Tabs of one session share it over a BroadcastChannel,
// in memory, so a new tab doesn't have to be approved again while another one is open.

import { onSessionEnd } from './session';

/** The header a request unlocks a Private account's data with (SPEC §8.5). */
export const KEY_HEADER = 'X-Relentless-Key';

type Message = { type: 'ask' } | { type: 'copy'; copy: string };

let copy: string | undefined;
let locked = false;
const listeners = new Set<() => void>();

const channel: BroadcastChannel | undefined =
  typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('relentless-key');

channel?.addEventListener('message', (event: MessageEvent<Message>) => {
  const message = event.data;
  if (message.type === 'ask') {
    if (copy) channel.postMessage({ type: 'copy', copy } satisfies Message);
  } else if (!copy) {
    take(message.copy);
  }
});

function changed() {
  listeners.forEach((listener) => listener());
}

function take(next: string) {
  copy = next;
  if (locked) {
    locked = false;
    changed();
  }
}

// Nothing about the key outlives the session.
onSessionEnd(() => {
  const had = copy !== undefined || locked;
  copy = undefined;
  locked = false;
  if (had) changed();
});

export const pageKey = {
  subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },

  /** Whether the server answered 423: the account is Private and this page holds no copy. */
  isLocked(): boolean {
    return locked;
  },

  /** The header value to send, if this page holds a copy. */
  header(): string | undefined {
    return copy;
  },

  /** A request was refused as locked (FR-KEY-04). Asks the other tabs for their copy first. */
  locked(): void {
    if (!copy) channel?.postMessage({ type: 'ask' } satisfies Message);
    if (!locked) {
      locked = true;
      changed();
    }
  },

  /** Keeps this page's copy, and hands it to the session's other tabs. */
  unlock(next: string): void {
    channel?.postMessage({ type: 'copy', copy: next } satisfies Message);
    copy = next;
    locked = false;
    changed();
  },
};

/** For tests only: back to a fresh page load. */
export function resetKeyForTests(): void {
  copy = undefined;
  locked = false;
  listeners.clear();
}
