import { useEffect, useState, type CSSProperties, type ReactNode } from 'react';
import styles from './GoalRing.module.css';

export interface GoalRingSegment {
  /** How far along, past 1 when beyond the target. */
  progress: number;
  /** A CSS colour for the goal's status. */
  colour: string;
}

interface Props {
  segments: GoalRingSegment[];
  size?: number;
  stroke?: number;
  /** Read out instead of the drawing. */
  label: string;
  children?: ReactNode;
  /** Fills from empty, one segment after another, for the day's first open. */
  reveal?: boolean;
}

/** How far past full a lap can go. */
const MAX_LAP = 0.5;
const GAP_DEGREES = 6;

/**
 * The goal ring (DESIGN.md §6 `GoalRing`), as on the phone: one segment per goal, 6° apart, each
 * filled by how far along its goal is in its status colour. A goal past its target laps its
 * segment with a thinner, darker arc just inside. On `reveal` the segments fill 80 ms apart.
 */
export function GoalRing({ segments, size = 116, stroke = 11, label, children, reveal = false }: Props) {
  const [shown, setShown] = useState(!reveal);
  useEffect(() => {
    if (shown) return;
    const frame = requestAnimationFrame(() => setShown(true));
    return () => cancelAnimationFrame(frame);
  }, [shown]);

  const n = segments.length;
  const radius = (size - stroke) / 2;
  const inner = radius - stroke * 0.95;
  const centre = size / 2;
  const seg = 360 / Math.max(1, n);
  const gap = n === 1 ? 0 : GAP_DEGREES;
  // Round caps reach past the arc's ends, so leave room for them.
  const cap = n === 1 ? 0 : (stroke / 2 / (radius * 2 * Math.PI)) * 360 * 2;
  const sweep = n === 1 ? 360 : seg - gap - cap * 2;

  const arc = (r: number, start: number, length: number) => {
    const circumference = 2 * Math.PI * r;
    return {
      r,
      strokeDasharray: `${(circumference * length) / 360} ${circumference}`,
      transform: `rotate(${start - 90} ${centre} ${centre})`,
    };
  };

  return (
    <figure className={styles.ring} role="img" aria-label={label} style={{ width: size, height: size }}>
      <svg viewBox={`0 0 ${size} ${size}`} width={size} height={size} aria-hidden>
        {segments.map((s, i) => {
          const start = seg * i + gap / 2 + cap / 2;
          const fill = Math.min(1, Math.max(0, s.progress));
          const lap = Math.min(MAX_LAP, Math.max(0, s.progress - 1));
          const style = { '--i': i, '--colour': s.colour } as CSSProperties;
          const track = arc(radius, start, sweep);
          const value = arc(radius, start, shown ? sweep * fill : 0);
          const extra = arc(inner, start, shown ? sweep * lap : 0);
          return (
            <g key={i} style={style}>
              <circle
                className={styles.track}
                cx={centre}
                cy={centre}
                strokeWidth={stroke}
                r={track.r}
                strokeDasharray={track.strokeDasharray}
                transform={track.transform}
              />
              {fill > 0 && (
                <circle
                  className={styles.fill}
                  data-testid="ring-segment"
                  cx={centre}
                  cy={centre}
                  strokeWidth={stroke}
                  r={value.r}
                  style={{ strokeDasharray: value.strokeDasharray }}
                  transform={value.transform}
                />
              )}
              {lap > 0 && (
                <circle
                  className={styles.lap}
                  cx={centre}
                  cy={centre}
                  strokeWidth={stroke * 0.45}
                  r={extra.r}
                  style={{ strokeDasharray: extra.strokeDasharray }}
                  transform={extra.transform}
                />
              )}
            </g>
          );
        })}
      </svg>
      {children && (
        <figcaption className={styles.centre} aria-hidden>
          {children}
        </figcaption>
      )}
    </figure>
  );
}
