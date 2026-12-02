import type { CSSProperties } from 'react';
import styles from './Bar.module.css';

interface Props {
  /** How full, from 0 to 1. */
  value: number;
  tone?: 'brand' | 'good' | 'warn';
  severity?: number;
  /** Read out instead of the bar. */
  label: string;
}

/** A thin progress bar on the track colour. */
export function Bar({ value, tone = 'brand', severity = 0, label }: Props) {
  const fill = Math.min(1, Math.max(0, value));
  const style = {
    '--fill': `${fill * 100}%`,
    '--severity': String(Math.min(1, Math.max(0, severity))),
  } as CSSProperties;
  return <div className={`${styles.track} ${styles[tone]}`} style={style} role="img" aria-label={label} />;
}
