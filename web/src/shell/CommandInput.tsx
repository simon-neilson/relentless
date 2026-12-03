import { PanelRight, Search } from 'lucide-react';
import { IconButton } from '../ui/IconButton';
import { KeyCap } from '../ui/KeyCap';
import { useGoalsLayout } from '../features/goals/data';
import { usePanel } from './panel';
import styles from './CommandInput.module.css';

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);
export const COMMAND_KEY = MAC ? '⌘K' : 'Ctrl K';

/** The top bar's "Ask or log…" pill and the panel toggle (WEB.md §3). Both open the side panel. */
export function TopBarActions() {
  const panel = usePanel();
  // In the Goals layout it finds as well as adds (FR-WEB-15).
  const finds = useGoalsLayout();
  return (
    <>
      <button
        type="button"
        className={styles.command}
        onClick={() => (finds ? panel.setFinding(true) : panel.ask())}
      >
        <Search aria-hidden />
        <span className={styles.hint}>{finds ? 'Find or add…' : 'Ask or log…'}</span>
        <KeyCap>{COMMAND_KEY}</KeyCap>
      </button>
      <IconButton
        label={panel.open ? 'Hide the side panel (\\)' : 'Show the side panel (\\)'}
        pressed={panel.open}
        onClick={panel.toggle}
      >
        <PanelRight aria-hidden />
      </IconButton>
    </>
  );
}
