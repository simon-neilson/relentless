import styles from './Train.module.css';

type Block = [left: number, top: number, width: number, height: number];

/** Muscle blocks on a 100 × 160 figure, given for its left side and mirrored, as on the phone. */
const FRONT: Record<string, Block[]> = {
  front_delts: [[22, 30, 12, 10]],
  side_delts: [[16, 32, 7, 12]],
  upper_chest: [[35, 30, 14, 7]],
  mid_chest: [[35, 37, 14, 8]],
  lower_chest: [[36, 45, 13, 5]],
  biceps: [[14, 45, 9, 18]],
  forearms: [[10, 64, 9, 22]],
  abs: [[41, 52, 8, 30]],
  obliques: [[33, 54, 7, 24]],
  quads: [[30, 92, 14, 34]],
  adductors: [[44, 94, 5, 22]],
  abductors: [[26, 90, 5, 18]],
  calves: [[32, 130, 10, 22]],
};

const BACK: Record<string, Block[]> = {
  upper_traps: [[37, 22, 12, 10]],
  rear_delts: [[22, 30, 12, 10]],
  side_delts: [[16, 32, 7, 12]],
  mid_back: [[37, 33, 12, 14]],
  lats: [[28, 40, 12, 22]],
  lower_back: [[40, 62, 9, 16]],
  triceps: [[14, 45, 9, 18]],
  forearms: [[10, 64, 9, 22]],
  glutes: [[32, 80, 17, 14]],
  hamstrings: [[31, 96, 13, 30]],
  calves: [[32, 130, 11, 22]],
};

interface Props {
  /** 0 to 1 by muscle key; a muscle not listed is unshaded. */
  intensity: Map<string, number>;
  /** What it shows in words; the table beside it has the detail. */
  label: string;
  /** A muscle to pick out, such as the table row under the pointer. */
  highlight?: string | null;
}

/**
 * Front and back, each muscle shaded by its share of the busiest muscle's weekly volume (FR-TRN-18).
 * Schematic, like the phone's: one rounded block per muscle.
 */
export function BodyMap({ intensity, label, highlight }: Props) {
  return (
    <svg className={styles.bodyMap} viewBox="0 0 210 174" role="img" aria-label={label}>
      {[FRONT, BACK].map((figure, index) => (
        <g key={index} transform={`translate(${index * 110}, 0)`}>
          <g className={styles.bodyOutline}>
            <circle cx="50" cy="12" r="9" />
            <rect x="26" y="24" width="48" height="64" rx="12" />
            <rect x="28" y="86" width="44" height="70" rx="10" />
          </g>
          {Object.entries(figure).map(([key, blocks]) => {
            const share = Math.min(1, Math.max(0, intensity.get(key) ?? 0));
            const fill =
              share === 0
                ? 'var(--color-surface-pill)'
                : `color-mix(in oklab, var(--color-accent-light) ${Math.round(share * 100)}%, color-mix(in srgb, var(--color-accent-blue) 25%, transparent))`;
            return blocks.flatMap(([left, top, width, height], b) =>
              [left, 100 - left - width].map((x, side) => (
                <rect
                  key={`${key}-${b}-${side}`}
                  x={x}
                  y={top}
                  width={width}
                  height={height}
                  rx="3"
                  fill={fill}
                  className={highlight === key ? styles.bodyHighlight : undefined}
                >
                  <title>{key.replace(/_/g, ' ')}</title>
                </rect>
              )),
            );
          })}
        </g>
      ))}
      <text x="50" y="171" className={styles.bodyCaption} textAnchor="middle">
        Front
      </text>
      <text x="160" y="171" className={styles.bodyCaption} textAnchor="middle">
        Back
      </text>
    </svg>
  );
}
