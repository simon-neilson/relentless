import { useEffect } from 'react';
import { useNavigate } from 'react-router';
import { AREAS } from './areas';
import { usePanel } from './panel';

/** Whether a key press is someone typing, so single-key shortcuts leave it alone. */
export function isTyping(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  return target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
}

/** The shell's own shortcuts (WEB.md §6): ⌘K, \, Esc and 1 to 5. Screens add their own. */
export function useShortcuts() {
  const panel = usePanel();
  const navigate = useNavigate();
  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.defaultPrevented) return;
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        panel.ask();
        return;
      }
      if (event.metaKey || event.ctrlKey || event.altKey) return;
      if (event.key === 'Escape' && panel.open) {
        panel.close();
        return;
      }
      if (isTyping(event.target)) return;
      if (event.key === '\\') {
        event.preventDefault();
        panel.toggle();
        return;
      }
      const main = AREAS.filter((area) => !area.personal);
      const index = Number(event.key) - 1;
      const area = Number.isInteger(index) && index >= 0 && index < 5 ? main[index] : undefined;
      if (area) {
        event.preventDefault();
        void navigate(area.path);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [panel, navigate]);
}
