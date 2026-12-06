import type { CSSProperties } from 'react';
import { whole } from '../../lib/format';
import { shareOf, type EnergyStepKind, type EnergySteps } from './energySteps';
import styles from './Today.module.css';

const LABELS: Record<EnergyStepKind, string> = {
  eaten: 'Eaten',
  resting: 'Resting burn',
  active: 'Active burn',
  steps: 'Steps burn',
  workouts: 'Workouts',
  other: 'Other',
};

interface Props {
  steps: EnergySteps;
  /** The balance is a surplus the person isn't aiming for: red, not blue. */
  surplus: boolean;
  /** Holding steady (NFR-UX-12): the ends read as over and under level, never surplus or deficit. */
  holding: boolean;
}

/** A position along the axis, as a percentage of the track. */
const pct = (steps: EnergySteps, kcal: number) => `${shareOf(steps, kcal) * 100}%`;

/** A bar from `from` to `to` along the axis. */
function span(steps: EnergySteps, from: number, to: number): CSSProperties {
  return {
    left: pct(steps, Math.min(from, to)),
    width: `${(Math.abs(to - from) / (steps.high - steps.low)) * 100}%`,
  };
}

/**
 * The day's energy as steps to the balance (FR-TRD-01, DESIGN.md §6): one row per part of the day on
 * a shared axis, a surplus to the left and a deficit to the right, then the balance with zero and
 * the target marked.
 */
export function EnergyStepsChart({ steps, surplus, holding }: Props) {
  const zero = { left: pct(steps, 0) };
  return (
    <div className={styles.steps}>
      <div className={styles.stepsAxis} aria-hidden>
        <span>{holding ? '← over level' : '← surplus'}</span>
        <span>{holding ? 'under level →' : 'deficit →'}</span>
      </div>
      <dl className={styles.stepsRows}>
        {steps.rows.map((row) => (
          <div key={row.kind} className={styles.stepsRow}>
            <dt className="muted">{LABELS[row.kind]}</dt>
            <dd>
              <span className={styles.statValue}>{whole(row.kcal)}</span> <span className="muted">kcal</span>
            </dd>
            <div className={styles.stepsTrack} aria-hidden>
              <span className={styles.stepsZero} style={zero} />
              <span className={styles.stepsBar} data-kind={row.kind} style={span(steps, row.from, row.to)} />
            </div>
          </div>
        ))}
        {steps.deficit != null && (
          <div className={styles.stepsRow}>
            <dt className="muted">Balance</dt>
            <dd />
            <div className={`${styles.stepsTrack} ${styles.stepsBalance}`} aria-hidden>
              <span
                className={styles.stepsBar}
                data-kind="balance"
                data-surplus={surplus || undefined}
                style={span(steps, 0, steps.deficit)}
              />
              <span className={styles.stepsZero} style={zero} />
              <span className={styles.stepsMark} style={zero}>
                0
              </span>
              {steps.target != null && (
                <>
                  <span className={styles.stepsTarget} style={{ left: pct(steps, steps.target) }} />
                  {steps.target !== 0 && (
                    <span
                      className={`${styles.stepsMark} ${styles.stepsTargetMark}`}
                      style={{ left: pct(steps, steps.target) }}
                    >
                      {whole(Math.abs(steps.target))}
                    </span>
                  )}
                </>
              )}
            </div>
          </div>
        )}
      </dl>
    </div>
  );
}
