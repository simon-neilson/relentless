import styles from './Wordmark.module.css';

/**
 * RELENTLESS. in the display font's capitals, filled with the brand gradient, and closed by a
 * full stop in `accent.blue` (DESIGN.md §2). The stop is a drawn dot rather than the font's
 * full stop, so its size and colour are the brand's at every size.
 */
export function Wordmark({ size = 19 }: { size?: number }) {
  return (
    <span className={styles.wordmark} style={{ fontSize: size }} role="img" aria-label="Relentless">
      <span className={styles.word} aria-hidden="true">
        RELENTLES<span className={styles.last}>S</span>
      </span>
      <span className={styles.stop} aria-hidden="true" />
    </span>
  );
}
