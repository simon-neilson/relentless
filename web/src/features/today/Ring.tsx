import styles from './Today.module.css';

interface Props {
  /** How much of the ring is filled, from 0 to 1 (eaten over burn). */
  fraction: number;
  value: string;
  caption: string;
  label: string;
  /** A surplus the person isn't aiming for: the ring and figure in red, not blue. */
  surplus?: boolean;
}

const SIZE = 168;
const STROKE = 14;
const RADIUS = (SIZE - STROKE) / 2;
const CIRCUMFERENCE = 2 * Math.PI * RADIUS;

/**
 * The energy ring (DESIGN.md §6 `EnergyRing`): the brand gradient on the track, the figure inside.
 * A surplus nobody aimed for is `status.error` red.
 */
export function Ring({ fraction, value, caption, label, surplus = false }: Props) {
  const fill = Math.min(1, Math.max(0, fraction));
  return (
    <figure
      className={[styles.ring, surplus && styles.ringSurplus].filter(Boolean).join(' ')}
      role="img"
      aria-label={label}
      data-surplus={surplus || undefined}
    >
      <svg viewBox={`0 0 ${SIZE} ${SIZE}`} width={SIZE} height={SIZE} aria-hidden>
        <defs>
          <linearGradient id="ring-gradient" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" className={styles.ringStart} />
            <stop offset="100%" className={styles.ringEnd} />
          </linearGradient>
        </defs>
        <circle className={styles.ringTrack} cx={SIZE / 2} cy={SIZE / 2} r={RADIUS} strokeWidth={STROKE} />
        <circle
          className={styles.ringFill}
          cx={SIZE / 2}
          cy={SIZE / 2}
          r={RADIUS}
          strokeWidth={STROKE}
          strokeDasharray={`${CIRCUMFERENCE * fill} ${CIRCUMFERENCE}`}
          transform={`rotate(-90 ${SIZE / 2} ${SIZE / 2})`}
        />
      </svg>
      <figcaption className={styles.ringText} aria-hidden>
        <span className={styles.ringValue}>{value}</span>
        <span className={styles.ringCaption}>{caption}</span>
      </figcaption>
    </figure>
  );
}
