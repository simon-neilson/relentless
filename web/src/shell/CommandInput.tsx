import { Search } from 'lucide-react';
import { KeyCap } from '../ui/KeyCap';
import { usePanel } from './panel';
import styles from './CommandInput.module.css';

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);
export const COMMAND_KEY = MAC ? '⌘K' : 'Ctrl K';

/** The top bar's "Find or add…" pill (WEB.md §3): opens Find or add, as ⌘K does (FR-WEB-15). */
export function TopBarActions() {
  const panel = usePanel();
  return (
    <button type="button" className={styles.command} onClick={() => panel.setFinding(true)}>
      <Search aria-hidden />
      <span className={styles.hint}>Find or add…</span>
      <KeyCap>{COMMAND_KEY}</KeyCap>
    </button>
  );
}
