import { useSyncExternalStore } from 'react';
import { session } from './session';

/** The session's status, re-rendering when it changes. */
export function useSession() {
  return useSyncExternalStore(session.subscribe, session.getState);
}
