import { useId } from 'react';
import figure from './body-map.json';
import styles from './Train.module.css';

interface Props {
  /** 0 to 1 by muscle key; a muscle not listed is unshaded. */
  intensity: Map<string, number>;
  /** What it shows in words; the table beside it has the detail. */
  label: string;
  /** A muscle to pick out, such as the table row under the pointer. */
  highlight?: string | null;
}

/** The part of the figure's 200 × 440 canvas it fills, and the gap between front and back. */
const CROP = { left: 18, top: 4, width: 164, height: 434 };
const GAP = 12;
const WIDTH = CROP.width * 2 + GAP;
const LEGEND_Y = CROP.height + 40;

/** The fill for a muscle doing `share` of the busiest muscle's volume, as on the phone. */
export function shade(share: number): string {
  return `color-mix(in oklab, var(--color-accent-light) ${Math.round(share * 100)}%, color-mix(in srgb, var(--color-accent-blue) 50%, transparent))`;
}

/**
 * Front and back, each muscle shaded by its share of the busiest muscle's weekly volume (FR-TRN-18).
 * The figure is drawn in tool/body_map.py and shared with the phone: an anatomical silhouette whose
 * muscles fill from a deep translucent blue to the light accent as they do more, with a soft glow
 * on the busiest. A muscle key the figure doesn't draw, such as one the user added, isn't shown.
 */
export function BodyMap({ intensity, label, highlight }: Props) {
  const id = useId();
  const glow = `${id}-glow`;
  const ramp = `${id}-ramp`;
  return (
    <svg className={styles.bodyMap} viewBox={`0 0 ${WIDTH} ${LEGEND_Y + 8}`} role="img" aria-label={label}>
      <defs>
        <filter id={glow} x="-30%" y="-30%" width="160%" height="160%">
          <feGaussianBlur stdDeviation="3" />
        </filter>
        <linearGradient id={ramp}>
          <stop offset="0" stopColor={shade(0.05)} />
          <stop offset="1" stopColor={shade(1)} />
        </linearGradient>
      </defs>
      {[figure.front, figure.back].map((view, index) => {
        const muscles = Object.entries(view.muscles).map(([key, paths]) => ({
          key,
          paths,
          share: Math.min(1, Math.max(0, intensity.get(key) ?? 0)),
        }));
        return (
          <g key={index} transform={`translate(${index * (CROP.width + GAP) - CROP.left}, ${-CROP.top})`}>
            <path d={figure.outline} className={styles.bodyOutline} />
            {view.neutral.map((d, n) => (
              <path key={n} d={d} className={styles.bodyMuscle} />
            ))}
            {muscles.map(({ key, paths, share }) => (
              <g
                key={key}
                className={
                  highlight === key ? `${styles.bodyMuscle} ${styles.bodyHighlight}` : styles.bodyMuscle
                }
                style={share > 0 ? { fill: shade(share) } : undefined}
              >
                <title>{key.replace(/_/g, ' ')}</title>
                {paths.map((d, n) => (
                  <path key={n} d={d} />
                ))}
              </g>
            ))}
            <g filter={`url(#${glow})`} className={styles.bodyGlow} aria-hidden="true">
              {muscles
                .filter(({ share }) => share > 0)
                .flatMap(({ key, paths, share }) =>
                  paths.map((d, n) => <path key={`${key}-${n}`} d={d} opacity={0.45 * share} />),
                )}
            </g>
          </g>
        );
      })}
      <text x={CROP.width / 2} y={CROP.height + 18} className={styles.bodyCaption} textAnchor="middle">
        Front
      </text>
      <text
        x={CROP.width * 1.5 + GAP}
        y={CROP.height + 18}
        className={styles.bodyCaption}
        textAnchor="middle"
      >
        Back
      </text>
      <text x={WIDTH / 2 - 44} y={LEGEND_Y} className={styles.bodyLegend} textAnchor="end">
        Less
      </text>
      <rect x={WIDTH / 2 - 36} y={LEGEND_Y - 6} width="72" height="5" rx="2.5" fill={`url(#${ramp})`} />
      <text x={WIDTH / 2 + 44} y={LEGEND_Y} className={styles.bodyLegend}>
        More
      </text>
    </svg>
  );
}
