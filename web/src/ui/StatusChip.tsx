import type { CSSProperties, ReactNode } from 'react';
import styles from './StatusChip.module.css';

export type Tone = 'good' | 'warn' | 'muted';

interface Props {
  tone: Tone;
  /** From 0 (behind's amber) to 1 (off track's red), for the warn tone. */
  severity?: number;
  icon?: ReactNode;
  children: ReactNode;
}

/** A status in its colour (DESIGN.md §2): good, amber running to red by how far off, or muted. */
export function StatusChip({ tone, severity = 0, icon, children }: Props) {
  const style = { '--severity': String(Math.min(1, Math.max(0, severity))) } as CSSProperties;
  return (
    <span className={`${styles.chip} ${styles[tone]}`} style={style}>
      {icon}
      {children}
    </span>
  );
}
