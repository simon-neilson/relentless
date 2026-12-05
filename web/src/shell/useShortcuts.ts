import { useEffect } from 'react';
import { useNavigate } from 'react-router';
import { categoryPath, useSessionMenu } from '../features/train/sessionMenu';
import { AREAS } from './areas';
import { usePanel } from './panel';

/** Whether a key press is someone typing, so single-key shortcuts leave it alone. */
export function isTyping(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  return target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
}

/**
 * The shell's own shortcuts (WEB.md §6): ⌘K for Find or add, Esc, ! for Something's off, and 1 to
 * 5, where 3 is your first session category. Screens add their own.
 */
export function useShortcuts({ somethingOff }: { somethingOff?: () => void } = {}) {
  const panel = usePanel();
  const navigate = useNavigate();
  const first = useSessionMenu().data?.categories?.[0]?.key;
  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.defaultPrevented) return;
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        // Finds, logs or asks from any page (FR-WEB-15, D77).
        panel.setFinding(true);
        return;
      }
      if (event.metaKey || event.ctrlKey || event.altKey) return;
      if (event.key === 'Escape' && panel.open) {
        panel.close();
        return;
      }
      if (isTyping(event.target)) return;
      // Something's off? from any screen, with a picture of it (FR-ADM-16).
      if (event.key === '!' && somethingOff) {
        event.preventDefault();
        somethingOff();
        return;
      }
      if (event.key === '3' && first) {
        event.preventDefault();
        void navigate(categoryPath(first));
        return;
      }
      const area = AREAS.find((a) => a.shortcut != null && String(a.shortcut) === event.key);
      if (area) {
        event.preventDefault();
        void navigate(area.path);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [panel, navigate, first, somethingOff]);
}
