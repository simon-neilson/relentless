import styles from './Sparkline.module.css';

/**
 * A small line of a metric's last days, with no axes (DESIGN §6, the phone's Sparkline). Gaps in
 * the values are stepped over. With fewer than two values it draws nothing.
 */
export function Sparkline({ values, label }: { values: (number | null | undefined)[]; label: string }) {
  const points = values
    .map((v, i) => (v == null || !Number.isFinite(v) ? null : { i, v }))
    .filter((p): p is { i: number; v: number } => p !== null);
  if (points.length < 2) return null;
  const width = 100;
  const height = 28;
  const pad = 2;
  const low = Math.min(...points.map((p) => p.v));
  const high = Math.max(...points.map((p) => p.v));
  const span = high - low || 1;
  const last = Math.max(1, values.length - 1);
  const xy = points.map((p) => {
    const x = (p.i / last) * width;
    const y = high === low ? height / 2 : pad + (1 - (p.v - low) / span) * (height - pad * 2);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });
  return (
    <svg
      className={styles.spark}
      viewBox={`0 0 ${width} ${height}`}
      preserveAspectRatio="none"
      role="img"
      aria-label={label}
    >
      <polyline points={xy.join(' ')} fill="none" vectorEffect="non-scaling-stroke" />
    </svg>
  );
}
