import type { CSSProperties } from 'react';
import type { GoalProgress } from '../../api/types';
import styles from './Today.module.css';

/**
 * A goal's milestones as a track (FR-GOAL-20): a segment each, filled once reached, an outline
 * once its date passed, and the next one filling in the goal's colour.
 */
export function MilestoneTrack({
  goal,
  warn,
  severity,
}: {
  goal: GoalProgress;
  warn: boolean;
  severity: number;
}) {
  const m = goal.milestones;
  const items = m?.items ?? [];
  if (!m || items.length === 0) return null;
  const fill = Math.min(1, Math.max(0, m.nextProgress ?? 0));
  return (
    <div
      className={styles.track}
      role="img"
      aria-label={`${goal.name}: ${m.reached ?? 0} of ${m.count ?? items.length} milestones reached`}
      data-testid="milestone-track"
    >
      {items.map((item) => (
        <span
          key={item.number}
          className={`${styles.segment} ${styles[`segment_${item.state ?? 'AHEAD'}`] ?? ''} ${warn ? styles.segmentWarn : ''}`}
          style={
            {
              '--fill': item.state === 'NEXT' ? `${fill * 100}%` : '0%',
              '--severity': String(severity),
            } as CSSProperties
          }
        />
      ))}
    </div>
  );
}
