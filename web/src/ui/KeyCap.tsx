import styles from './KeyCap.module.css';

/** A key as a small pill, for shortcuts. */
export function KeyCap({ children }: { children: string }) {
  return <kbd className={styles.key}>{children}</kbd>;
}
