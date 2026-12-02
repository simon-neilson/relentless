import { PanelRight, Search } from 'lucide-react';
import { IconButton } from '../ui/IconButton';
import { KeyCap } from '../ui/KeyCap';
import { usePanel } from './panel';
import styles from './CommandInput.module.css';

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);
export const COMMAND_KEY = MAC ? '⌘K' : 'Ctrl K';

/** The top bar's "Ask or log…" pill and the panel toggle (WEB.md §3). Both open the side panel. */
export function TopBarActions() {
  const panel = usePanel();
  return (
    <>
      <button type="button" className={styles.command} onClick={panel.ask}>
        <Search aria-hidden />
        <span className={styles.hint}>Ask or log…</span>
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
