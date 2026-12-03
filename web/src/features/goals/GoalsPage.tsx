import { Link } from 'react-router';
import { ChevronRight, TrendingUp } from 'lucide-react';
import type { GoalProgress } from '../../api/types';
import { isoDate, parseIsoDate, today } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { MISSING } from '../../lib/format';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { StatusChip } from '../../ui/StatusChip';
import { GOAL_STATUS, goalTone } from '../today/Cards';
import { useGoals } from '../today/data';
import { useGoalLifecycle, usePastGoals, figureMetric } from './data';
import styles from './Goals.module.css';

const longDate = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * The Goals screen of the Goals layout (FR-GOAL-15, FR-WEB-14): each goal, opening its page, then
 * Everything else and Past goals.
 */
export default function GoalsPage() {
  const day = isoDate(today());
  const goals = useGoals(day).data?.goals ?? [];
  return (
    <Page title="Goals">
      <div className={styles.column}>
        <GlassCard aria-labelledby="goals-list">
          <h2 id="goals-list" className="label">
            Your goals
          </h2>
          {goals.length === 0 ? (
            <p className="muted">Your goals show here once you’ve set them with your coach.</p>
          ) : (
            <ul className={styles.list}>
              {goals.map((goal) => (
                <li key={goal.id}>
                  <GoalLink goal={goal} />
                </li>
              ))}
            </ul>
          )}
        </GlassCard>
        <GlassCard aria-labelledby="goals-everything">
          <h2 id="goals-everything" className="label">
            Everything else
          </h2>
          <Link to="/trends" className={styles.row}>
            <span className={styles.rowName}>Every chart, with your goals’ figures among them</span>
            <TrendingUp aria-hidden />
            <ChevronRight aria-hidden />
          </Link>
        </GlassCard>
        <PastGoals />
      </div>
    </Page>
  );
}

function GoalLink({ goal }: { goal: GoalProgress }) {
  const figure = goal.kind === 'HABIT' ? null : figureText(figureMetric(goal.metric), goal.value, goal.unit);
  return (
    <Link to={`/goals/${goal.id}`} className={styles.row}>
      <span className={styles.rowName}>{goal.name}</span>
      <span className="muted">{figure}</span>
      <StatusChip tone={goalTone(goal.status)} severity={goal.severity ?? 0}>
        {GOAL_STATUS[goal.status ?? ''] ?? MISSING}
      </StatusChip>
    </Link>
  );
}

/** Past goals (FR-GOAL-22): every retired goal, with a way to make it active again. */
function PastGoals() {
  const past = usePastGoals().data?.goals ?? [];
  const lifecycle = useGoalLifecycle();
  if (past.length === 0) return null;
  return (
    <GlassCard aria-labelledby="goals-past">
      <h2 id="goals-past" className="label">
        Past goals
      </h2>
      <ul className={styles.list}>
        {past.map(({ goal, reachedOn, retiredOn }) => {
          const on = parseIsoDate(reachedOn ?? retiredOn);
          return (
            <li key={goal?.id} className={styles.row}>
              <span className={styles.rowName}>{goal?.name}</span>
              <span className="muted">
                {on ? `${reachedOn ? 'Reached' : 'Retired'} ${longDate.format(on)}` : ''}
              </span>
              <Button
                variant="ghost"
                disabled={lifecycle.isPending}
                onClick={() => lifecycle.mutate({ id: goal!.id!, action: 'REACTIVATE' })}
              >
                Make active
              </Button>
            </li>
          );
        })}
      </ul>
    </GlassCard>
  );
}
