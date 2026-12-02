import styles from './Wordmark.module.css';

export function Wordmark({ size = 19 }: { size?: number }) {
  return (
    <span className={styles.wordmark} style={{ fontSize: size }}>
      RELENTLESS
    </span>
  );
}
