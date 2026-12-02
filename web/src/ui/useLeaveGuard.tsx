import { useCallback, useEffect, useRef } from 'react';
import { useBlocker } from 'react-router';
import { ConfirmDialog } from './ConfirmDialog';

/**
 * Asks before unsaved edits are left behind: moving to another screen in the app asks on the page,
 * and closing or reloading the tab asks through the browser. Nothing is kept in the browser
 * (FR-WEB-11), so leaving loses the edits.
 *
 * `allow()` lets the next move through without asking, for a save or an explicit discard.
 */
export function useLeaveGuard(dirty: boolean) {
  const bypass = useRef(false);
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      dirty &&
      !bypass.current &&
      (currentLocation.pathname !== nextLocation.pathname || currentLocation.search !== nextLocation.search),
  );

  useEffect(() => {
    if (!dirty) {
      bypass.current = false;
      return;
    }
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const allow = useCallback(() => {
    bypass.current = true;
  }, []);

  const prompt =
    blocker.state === 'blocked' ? (
      <ConfirmDialog
        title="Leave without saving?"
        confirm="Leave"
        cancel="Keep editing"
        onConfirm={() => blocker.proceed()}
        onCancel={() => blocker.reset()}
      >
        Your changes here haven’t been saved, and they aren’t kept anywhere else.
      </ConfirmDialog>
    ) : null;

  return { allow, prompt };
}
