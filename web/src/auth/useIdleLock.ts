import { useEffect } from 'react';
import { session } from './session';

const EVENTS = ['pointerdown', 'pointermove', 'keydown', 'wheel', 'touchstart'] as const;
const SHARE_EVERY_MS = 30_000;

/**
 * Locks the web after `minutes` without input in any tab (FR-WEB-03). Locking ends the session,
 * so nothing loaded stays in memory and a reload can't get past it; signing in again with Google
 * carries on at the same address.
 */
export function useIdleLock(minutes: number, onLock: () => void) {
  useEffect(() => {
    const limit = minutes * 60_000;
    let last = Date.now();
    let lastShared = 0;
    const channel =
      typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('relentless-activity');

    const active = () => {
      last = Date.now();
      if (last - lastShared > SHARE_EVERY_MS) {
        lastShared = last;
        channel?.postMessage(last);
      }
    };
    channel?.addEventListener('message', (event: MessageEvent<number>) => {
      last = Math.max(last, event.data);
    });
    EVENTS.forEach((name) => window.addEventListener(name, active, { passive: true }));
    const timer = window.setInterval(() => {
      if (Date.now() - last >= limit) {
        onLock();
        void session.signOut('locked');
      }
    }, 15_000);

    return () => {
      window.clearInterval(timer);
      EVENTS.forEach((name) => window.removeEventListener(name, active));
      channel?.close();
    };
  }, [minutes, onLock]);
}
