import type { CSSProperties } from 'react';
import styles from './Bar.module.css';

interface Props {
  /** How full, from 0 to 1. */
  value: number;
  tone?: 'brand' | 'good' | 'warn' | 'muted';
  severity?: number;
  /** Read out instead of the bar. */
  label: string;
  /**
   * A goal's bar (DESIGN.md §6 `GoalBar`): 10 px, its last 22 px fading to white so the end reads
   * as charged, filling from its last value.
   */
  goal?: boolean;
  /** Where the pace line is today, 0 to 1, for a by-date goal. */
  pace?: number | null;
}

/** A progress bar on the track colour. */
export function Bar({ value, tone = 'brand', severity = 0, label, goal = false, pace }: Props) {
  const fill = Math.min(1, Math.max(0, value));
  const style = {
    '--fill': `${fill * 100}%`,
    '--severity': String(Math.min(1, Math.max(0, severity))),
  } as CSSProperties;
  return (
    <div
      className={[styles.track, styles[tone], goal && styles.goal].filter(Boolean).join(' ')}
      style={style}
      role="img"
      aria-label={label}
    >
      <span className={styles.fill} />
      {pace != null && (
        <span
          className={styles.pace}
          data-testid="pace-tick"
          style={{ left: `${Math.min(1, Math.max(0, pace)) * 100}%` }}
        />
      )}
    </div>
  );
}
