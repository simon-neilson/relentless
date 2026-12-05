import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState, type CSSProperties } from 'react';
import { Link, useNavigate } from 'react-router';
import {
  ArrowRight,
  Check,
  CircleAlert,
  CircleCheck,
  Flame,
  MoveRight,
  Sparkles,
  TrendingDown,
  TrendingUp,
  TriangleAlert,
} from 'lucide-react';
import { api } from '../../api/client';
import type { DayResponse, DayTile, GoalProgress, TodayBriefing, TodayLine } from '../../api/types';
import { addDays, formatClock, isoDate } from '../../lib/dates';
import { figureOf } from '../../lib/figures';
import { MISSING, oneDp, whole } from '../../lib/format';
import { firstTime, useAnimatedFigure } from '../../lib/motion';
import { Bar } from '../../ui/Bar';
import { GlassCard } from '../../ui/GlassCard';
import { GoalRing } from '../../ui/GoalRing';
import { Sparkline } from '../../ui/Sparkline';
import { StatusChip, type Tone } from '../../ui/StatusChip';
import { CoachMarkdown } from '../coach/CoachMarkdown';
import { digest } from '../coach/markdown';
import { energyBudget, isUnplannedSurplus, levelInWords, type EnergyBudget } from './budget';
import { dayKeys } from './data';
import { MetricFlag } from '../metrics/MetricFlag';
import { isShown, looksWrong, noSourceLine, type MetricStateView } from '../metrics/states';
import { KG_PER_LB } from '../train/units';
import { useTrends, type TrendResponse } from '../trends/data';
import { goalsLineParts } from './goalsLine';
import { milestoneReachedText, milestoneText } from './milestones';
import { MilestoneTrack } from './MilestoneTrack';
import { Ring } from './Ring';
import { settingsPath } from '../settings/settingsIndex';
import styles from './Today.module.css';

// ---- Goals ---------------------------------------------------------------------------------

export const GOAL_STATUS: Record<string, string> = {
  DONE: 'Done',
  ON_TRACK: 'On track',
  BEHIND: 'Behind',
  OFF_TRACK: 'Off track',
  TO_GO: 'To go',
  TOO_EARLY: 'Too early',
  NO_DATA: 'No data',
  PAUSED: 'Paused',
};

/**
 * A goal's status in a word. One waiting for its metric's first data says so rather than No data
 * (FR-MET-07).
 */
export function goalStatusWord(goal: GoalProgress): string {
  if (goal.source?.hold === 'WAITING_FOR_DATA') return 'Waiting for data';
  const toGo = goalToGo(goal);
  const word = toGo ? `${toGo} to go` : (GOAL_STATUS[goal.status ?? ''] ?? MISSING);
  // Judged on the day's deficit while weigh-ins are too few (FR-GOAL-04, D75).
  return goal.onDeficit ? `${word} on today’s deficit` : word;
}

/** Counts said without their unit in "1 to go"; any other measure keeps it: "41 g to go". */
const COUNTS = new Set(['sessions', 'times', 'days', 'workouts']);

/**
 * How much a goal still needs while its day, week or month is open ("1", "41 g"), or null when it
 * isn't To go or nothing is left. As the phone's goalToGo.
 */
export function goalToGo(goal: Pick<GoalProgress, 'status' | 'target' | 'value' | 'unit'>): string | null {
  if (goal.status !== 'TO_GO' || goal.target == null) return null;
  const left = goal.target - (goal.value ?? 0);
  const unit = goal.unit ?? '';
  const amount = goalAmount(left, unit);
  if (left <= 0 || amount === '0') return null;
  return !unit || COUNTS.has(unit) ? amount : `${amount} ${unit}`;
}

/** Why a goal is held by its metric's source, in a line: waiting for data or paused by itself. */
export function goalHoldLine(goal: GoalProgress): string | null {
  const view = goal.source?.metric;
  if (!view) return null;
  if (goal.source?.hold === 'WAITING_FOR_DATA')
    return `Waiting for data. ${noSourceLine(view, 'Health Connect')}`;
  if (goal.source?.hold === 'PAUSED')
    return `Paused: ${view.label ?? view.metric} stopped coming in. It picks up again by itself when data comes back, and it isn’t counted as missed.`;
  return null;
}

export function goalTone(status: string | undefined): Tone {
  if (status === 'DONE' || status === 'ON_TRACK') return 'good';
  if (status === 'BEHIND' || status === 'OFF_TRACK') return 'warn';
  return 'muted';
}

/** A status's colour (DESIGN.md §2), as on the phone: amber running to red by how far off. */
function goalColour(status: string | undefined, severity: number | undefined): string {
  if (status === 'DONE' || status === 'ON_TRACK') return 'var(--color-status-good)';
  if (status === 'BEHIND' || status === 'OFF_TRACK') {
    const share = Math.round(Math.min(1, Math.max(0, severity ?? 0)) * 100);
    return `color-mix(in oklab, var(--color-status-behind), var(--color-status-error) ${share}%)`;
  }
  return 'var(--color-text-muted)';
}

/** Where a by-date goal's pace line is today, as a share of the way; null for any other goal. */
function paceShare(goal: GoalProgress): number | null {
  const { start, expected, target } = goal;
  if (goal.cadence !== 'BY_DATE' || start == null || expected == null || target == null || target === start) {
    return null;
  }
  return Math.min(1, Math.max(0, (expected - start) / (target - start)));
}

const WHOLE_UNITS = new Set(['sessions', 'times', 'days', 'g', 'kcal', 'steps', 'workouts', 'min']);

function goalAmount(value: number | null | undefined, unit: string): string {
  return WHOLE_UNITS.has(unit) ? whole(value) : oneDp(value);
}

/**
 * The top of Today (DESIGN.md §6 `GoalHero`, FR-GOAL-05, FR-GOAL-13): the goal ring beside how
 * many goals are on track, and Today's line under a hairline with its figures in bold and the goal
 * to watch in its status colour. It spans the page, the one glass hero on it.
 */
export function GoalHero({
  goals,
  line,
  isToday,
  reveal,
}: {
  goals: GoalProgress[];
  line?: TodayLine | null;
  isToday: boolean;
  reveal: boolean;
}) {
  const total = goals.length;
  const good = goals.filter((g) => goalTone(g.status) === 'good').length;
  const count = Math.round(useAnimatedFigure(good, { revealFrom: reveal ? 0 : undefined }));
  const parts = goalsLineParts(line);
  const watch = (line?.items ?? []).find((i) => i.status === 'BEHIND' || i.status === 'OFF_TRACK');
  const watchGoal = goals.find((g) => g.id && g.id === watch?.goalId);
  const watchColour = goalColour(watch?.status, watchGoal?.severity);
  return (
    <GlassCard
      hero
      tint
      className={`${styles.card} ${styles.wide} ${styles.hero}`}
      aria-label="Your goals today"
    >
      <div className={styles.heroTop}>
        <GoalRing
          size={150}
          stroke={13}
          reveal={reveal}
          label={`${good} of ${total} goals on track`}
          segments={goals.map((g) => ({
            progress: g.progress ?? 0,
            colour: goalColour(g.status, g.severity),
          }))}
        >
          <span className={styles.ringValue}>
            {good}/{total}
          </span>
          <span className={styles.ringCaption}>on track</span>
        </GoalRing>
        <div aria-hidden>
          <p className={styles.heroCount}>
            {count} of {total}
          </p>
          <p className="muted">
            {total === 1 ? 'goal' : 'goals'} on track{isToday ? ' today' : ''}
          </p>
        </div>
      </div>
      {parts && (
        <p className={styles.heroLine} data-testid="goals-line">
          {parts.map((p, i) =>
            p.kind === 'watch' ? (
              <strong key={i} className={styles.watch} style={{ color: watchColour }}>
                <CircleAlert aria-hidden />
                {p.text}
              </strong>
            ) : p.kind === 'figure' ? (
              <strong key={i}>{p.text}</strong>
            ) : (
              <span key={i}>{p.text}</span>
            ),
          )}
        </p>
      )}
    </GlassCard>
  );
}

/**
 * Your goals (FR-GOAL-04, FR-GOAL-05): the hero, then each goal with its figure, its bar and
 * status. On the day's first open they rise in, once (DESIGN.md §4).
 */
export function GoalsCard({
  goals,
  date,
  line,
  isToday = true,
}: {
  goals: GoalProgress[];
  date: string;
  line?: TodayLine | null;
  isToday?: boolean;
}) {
  const [reveal] = useState(() => goals.length > 0 && firstTime(`today-goals-${date}`));
  return (
    <>
      {goals.length > 0 && (
        <div className={`${styles.wide} ${reveal ? 'rise' : ''}`}>
          <GoalHero goals={goals} line={line} isToday={isToday} reveal={reveal} />
        </div>
      )}
      <GlassCard
        className={`${styles.card} ${styles.wide} ${reveal ? 'rise' : ''}`}
        style={{ '--rise-index': 1 } as CSSProperties}
        aria-labelledby="goals-title"
      >
        <header className={styles.cardHead}>
          <h2 id="goals-title">Your goals</h2>
          <span className="muted">{goals.length === 1 ? '1 goal' : `${goals.length} goals`}</span>
        </header>
        {goals.length === 0 ? (
          <p className="muted">Your goals show here once you’ve set them with your coach.</p>
        ) : (
          <ul className={styles.goals}>
            {goals.map((goal) => (
              <GoalRow key={goal.id} goal={goal} date={date} />
            ))}
          </ul>
        )}
      </GlassCard>
    </>
  );
}

function GoalRow({ goal, date }: { goal: GoalProgress; date: string }) {
  const tone = goalTone(goal.status);
  const status = goalStatusWord(goal);
  const hold = goalHoldLine(goal);
  const habit = goal.kind === 'HABIT';
  const unit = goal.unit ?? '';
  const counted =
    !habit &&
    goal.value != null &&
    goal.target != null &&
    goal.status !== 'PAUSED' &&
    (goal.cadence === 'DAILY' || goal.cadence === 'WEEKLY' || goal.cadence === 'MONTHLY');
  const streak = goal.streak ?? 0;
  const streakUnit = goal.cadence === 'WEEKLY' ? 'week' : 'day';
  const milestone = milestoneText(goal);
  const reached = milestoneReachedText(goal, date);
  const navigate = useNavigate();
  const page = goal.id ? `/goals/${goal.id}` : null;
  return (
    // The whole row opens the goal's page (FR-GOAL-15); its name is the link for the keyboard, and
    // a habit's tick button keeps its own click.
    <li
      className={`${styles.goal} ${page ? styles.goalOpens : ''}`}
      onClick={(event) => {
        if (!page || (event.target as HTMLElement).closest('button, a')) return;
        void navigate(page);
      }}
    >
      <div className={styles.goalTop}>
        <div className={styles.goalText}>
          {reached && <p className={styles.milestoneReached}>{reached}</p>}
          <p className={styles.goalName}>
            {page ? (
              <Link to={page} className={styles.goalLink}>
                {goal.name}
              </Link>
            ) : (
              goal.name
            )}
          </p>
          {goal.summary && goal.summary !== goal.name && <p className="muted">{goal.summary}</p>}
          {milestone && <p className={styles.milestone}>{milestone}</p>}
        </div>
        {counted && (
          <p className={styles.goalFigure}>
            {goalAmount(goal.value, unit)} <small>/ {goalAmount(goal.target, unit)}</small>
          </p>
        )}
        {habit && goal.id && (
          <HabitTick id={goal.id} date={date} ticked={!!goal.ticked} name={goal.name ?? ''} />
        )}
      </div>
      {!habit && goal.milestones && (
        <MilestoneTrack goal={goal} warn={tone === 'warn'} severity={goal.severity ?? 0} />
      )}
      {!habit && !goal.milestones && (
        <Bar
          goal
          value={goal.progress ?? 0}
          tone={tone === 'good' ? 'good' : tone === 'warn' ? 'warn' : 'muted'}
          severity={goal.severity ?? 0}
          pace={paceShare(goal)}
          label={`${goal.name}: ${Math.round(Math.min(1, Math.max(0, goal.progress ?? 0)) * 100)}%`}
        />
      )}
      {!habit && (goal.parts?.length ?? 0) > 0 && (
        // A goal made of several, such as a budget's limits (FR-MON-11).
        <ul className={styles.goalParts}>
          {goal.parts?.map((part) => (
            <li key={part.metric}>
              <span>{part.name}</span>
              <span>
                {goalAmount(part.value, unit)} <small>/ {goalAmount(part.target, unit)}</small>
              </span>
            </li>
          ))}
        </ul>
      )}
      {hold && <p className="muted caption">{hold}</p>}
      {goal.judgedTo && (
        <p className="muted">Judged to {judgedDay.format(new Date(`${goal.judgedTo}T00:00:00`))}</p>
      )}
      <div className={styles.goalMeta}>
        <StatusChip tone={tone} severity={goal.severity ?? 0}>
          {status}
        </StatusChip>
        {goal.source?.hold === 'LATE' && goal.source.metric && (
          <MetricFlag view={goal.source.metric} hub="Health Connect" />
        )}
        {streak >= 3 && (goal.cadence === 'DAILY' || goal.cadence === 'WEEKLY') && (
          <span className={styles.streak} aria-label={`${streak} ${streakUnit}s in a row`}>
            <Flame aria-hidden />
            {streak} {streakUnit}s
          </span>
        )}
      </div>
    </li>
  );
}

/** The last day a goal's figures are complete for (FR-MON-09), such as "24 Nov". */
const judgedDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

function HabitTick({ id, date, ticked, name }: { id: string; date: string; ticked: boolean; name: string }) {
  const client = useQueryClient();
  const tick = useMutation({
    mutationFn: async (on: boolean) => {
      const params = { params: { path: { id, date } } };
      const result = on
        ? await api.PUT('/api/v1/goals/{id}/ticks/{date}', params)
        : await api.DELETE('/api/v1/goals/{id}/ticks/{date}', params);
      if (!result.response.ok) throw new Error(String(result.response.status));
    },
    onSettled: () => client.invalidateQueries({ queryKey: dayKeys.goals(date) }),
  });
  const on = tick.isPending ? !!tick.variables : ticked;
  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={on}
      aria-label={`${name}: done ${on ? '' : 'not '}today`}
      className={styles.tick}
      onClick={() => tick.mutate(!on)}
    >
      {on && <Check aria-hidden />}
    </button>
  );
}

// ---- Calories left -------------------------------------------------------------------------

/** Calories left in today's budget (FR-TRD-07), worded for holding steady (NFR-UX-12). */
export function BudgetCard({ day, holding }: { day: DayResponse; holding: boolean }) {
  if (day.out == null) return null;
  const budget = energyBudget(day);
  const partial = !!day.partial;
  if (!budget) {
    return (
      <GlassCard className={styles.card} aria-label="Calories left">
        <p className="label">Calories left</p>
        <p className="muted">
          Set a target deficit with your coach to see how many calories are left in today’s budget.
        </p>
      </GlassCard>
    );
  }
  const left = budget.left;
  const tone: Tone = budget.status === 'onTrack' ? 'good' : 'warn';
  const status =
    budget.status === 'onTrack'
      ? 'On track'
      : budget.status === 'behind'
        ? holding
          ? 'A little over'
          : 'Behind target'
        : 'Over budget';
  const icon =
    budget.status === 'onTrack' ? (
      <CircleCheck aria-hidden />
    ) : budget.status === 'behind' ? (
      <TriangleAlert aria-hidden />
    ) : (
      <CircleAlert aria-hidden />
    );
  const unit = left < 0 ? 'kcal over budget' : partial ? 'kcal left' : 'kcal under budget';
  const target =
    budget.basis === 'intakeLimit'
      ? `Your daily limit is ${whole(budget.budget)} kcal`
      : holding
        ? 'Holding steady'
        : `Target deficit ${whole(budget.targetDeficit)} kcal`;
  return (
    <GlassCard className={styles.card} aria-labelledby="budget-title">
      <header className={styles.cardHead}>
        <h2 id="budget-title" className="label">
          Calories left
        </h2>
        <StatusChip tone={tone} severity={budget.severity} icon={icon}>
          {status}
        </StatusChip>
      </header>
      <p
        className={styles.bigFigure}
        data-tone={tone}
        style={{ '--severity': String(budget.severity) } as React.CSSProperties}
      >
        <span className={styles.bigValue}>{whole(Math.abs(left))}</span> <span>{unit}</span>
      </p>
      <BudgetBar budget={budget} tone={tone} />
      <p>
        Budget {whole(budget.budget)} kcal · eaten {whole(budget.eaten)} kcal
      </p>
      <p className="muted">
        {target} · {deficitWords(budget, holding, partial)}
      </p>
    </GlassCard>
  );
}

function deficitWords(budget: EnergyBudget, holding: boolean, partial: boolean): string {
  const deficit = budget.deficit;
  if (holding) {
    const level = levelInWords(-deficit);
    return partial ? `on course to finish ${level}` : `the day finished ${level}`;
  }
  if (partial) {
    return deficit >= 0
      ? `on course for a ${whole(deficit)} kcal deficit`
      : `on course for a ${whole(-deficit)} kcal surplus`;
  }
  return deficit >= 0
    ? `the day’s deficit was ${whole(deficit)} kcal`
    : `the day’s surplus was ${whole(-deficit)} kcal`;
}

function BudgetBar({ budget, tone }: { budget: EnergyBudget; tone: Tone }) {
  const full = Math.max(budget.budget, budget.eaten, 1);
  const eaten = Math.min(1, Math.max(0, budget.eaten / full));
  const mark = Math.min(1, Math.max(0, budget.budget / full));
  const over = budget.eaten > budget.budget && budget.budget > 0;
  return (
    <div
      className={styles.budgetBar}
      role="img"
      aria-label={`Eaten ${whole(budget.eaten)} of a ${whole(budget.budget)} kcal budget`}
      style={
        {
          '--eaten': `${eaten * 100}%`,
          '--mark': `${mark * 100}%`,
          '--severity': String(budget.severity),
        } as React.CSSProperties
      }
      data-tone={tone}
    >
      {over && <span className={styles.budgetMark} />}
    </div>
  );
}

// ---- Energy ring ----------------------------------------------------------------------------

interface EnergyProps {
  day: DayResponse;
  /** The share of the day gone, for an open day: only that much of the resting burn counts yet. */
  share: number;
  holding: boolean;
}

/** The day's energy (FR-TRD-01): the balance so far in the ring, then what went in and out. */
export function EnergyCard({ day, share, holding }: EnergyProps) {
  const partial = !!day.partial;
  const bmr = day.estimatedBmr;
  const fullBmr = bmr?.value ?? null;
  const notYet = fullBmr == null ? 0 : fullBmr * (1 - share);
  const intake = day.intake?.kcal ?? null;
  const out = day.out == null ? null : day.out - notYet;
  const balance = day.balance == null ? null : day.balance + notYet;
  const bmrSoFar = fullBmr == null ? null : fullBmr * share;
  const fraction = intake == null || out == null || out <= 0 ? 0 : intake / out;

  // The few words its working says beside the figure (SPEC §5.3). The server writes them, so Today
  // and the working never differ.
  let bmrNote: string | null = bmr?.note ?? null;
  if (share < 1 && fullBmr != null) {
    const ofDay = `so far, of ${whole(fullBmr)} today`;
    bmrNote = bmrNote ? `${ofDay} · ${bmrNote}` : ofDay;
  }

  const caption = ringCaption(balance, partial, holding);
  const label =
    balance == null
      ? 'No balance yet'
      : `${whole(Math.abs(balance))} kcal ${caption.replace(/^kcal,? ?/, '')}`;
  const parts = day.activeParts;
  return (
    <GlassCard className={styles.card} aria-label="Energy">
      <div className={styles.energy}>
        <Ring
          fraction={fraction}
          value={whole(balance == null ? null : Math.abs(balance))}
          caption={caption}
          label={label}
          surplus={isUnplannedSurplus(day, balance, holding)}
        />
        <dl className={styles.statLines}>
          <StatLine label="Eaten" value={whole(intake)} />
          <StatLine label="Active burn" value={whole(day.activeKcal)} />
          <StatLine
            label="Resting burn"
            value={whole(bmrSoFar)}
            note={bmrNote}
            warning={!!bmr?.lowConfidence}
          />
        </dl>
      </div>
      {parts && (
        <dl className={styles.parts}>
          <StatLine label="Steps burn" value={whole(parts.stepsKcal)} />
          <StatLine label="Workouts" value={whole(parts.workoutsKcal)} />
          <StatLine label="Other" value={whole(parts.otherKcal)} />
        </dl>
      )}
    </GlassCard>
  );
}

function ringCaption(balance: number | null, partial: boolean, holding: boolean): string {
  if (balance == null) return partial ? 'kcal so far' : 'kcal balance';
  const level = Math.round(balance) === 0;
  if (holding) {
    if (level) return partial ? 'kcal, level so far' : 'kcal, level';
    if (balance > 0) return partial ? 'kcal over level so far' : 'kcal over level';
    return partial ? 'kcal under level so far' : 'kcal under level';
  }
  if (balance > 0) return partial ? 'kcal surplus so far' : 'kcal surplus';
  return partial ? 'kcal deficit so far' : 'kcal deficit';
}

function StatLine({
  label,
  value,
  note,
  warning,
}: {
  label: string;
  value: string;
  note?: string | null;
  warning?: boolean;
}) {
  return (
    <div className={styles.statLine}>
      <dt className="muted">{label}</dt>
      <dd>
        <span className={styles.statValue}>{value}</span> <span className="muted">kcal</span>
        {note && <span className={`${styles.statNote} ${warning ? styles.warning : ''}`}>{note}</span>}
      </dd>
    </div>
  );
}

// ---- Macros ---------------------------------------------------------------------------------

const MACROS: { label: string; key: 'proteinG' | 'carbsG' | 'fatG' | 'fibreG'; metric: string }[] = [
  { label: 'Protein', key: 'proteinG', metric: 'intake.protein' },
  { label: 'Carbs', key: 'carbsG', metric: 'intake.carbs' },
  { label: 'Fat', key: 'fatG', metric: 'intake.fat' },
  { label: 'Fibre', key: 'fibreG', metric: 'intake.fibre' },
];

/** Protein against its target, with carbs, fat and fibre (the phone's macros card, opened out). */
export function MacrosCard({ day }: { day: DayResponse }) {
  // The person's own target first, then a default from the budget (FR-TRD-17).
  const target = (metric: string) =>
    day.targets?.find((t) => t.metric === metric && !t.byDefault) ??
    day.targets?.find((t) => t.metric === metric) ??
    null;
  return (
    <GlassCard className={styles.card} aria-labelledby="macros-title">
      <h2 id="macros-title" className="label">
        Macros
      </h2>
      <ul className={styles.macros}>
        {MACROS.map(({ label, key, metric }) => {
          const value = day.intake?.[key] ?? null;
          const aim = target(metric);
          const goal = aim?.value ?? null;
          // A default from the day's budget, for a macro without a target of its own (FR-TRD-17).
          const byDefault = aim?.byDefault === true;
          const over = goal != null && value != null && value > goal && metric !== 'intake.fibre';
          return (
            <li key={key} className={styles.macro}>
              <div className={styles.macroHead}>
                <span>{label}</span>
                <span>
                  <strong>{whole(value)} g</strong>
                  {goal != null && (
                    <span className="muted">
                      {' '}
                      of {whole(goal)} g{byDefault ? ', default' : ''}
                    </span>
                  )}
                </span>
              </div>
              <Bar
                value={goal ? (value ?? 0) / goal : 0}
                tone={over ? 'warn' : 'brand'}
                label={
                  goal != null
                    ? `${label}: ${whole(value)} g of ${whole(goal)} g ${byDefault ? 'default target' : 'target'}`
                    : `${label}: ${whole(value)} g eaten`
                }
              />
            </li>
          );
        })}
      </ul>
      {day.targets?.some((t) => t.byDefault) && (
        <Link className={styles.cardFootLink} to={settingsPath('details', 'defaultMacros')}>
          Change defaults
        </Link>
      )}
    </GlassCard>
  );
}

// ---- Coach ----------------------------------------------------------------------------------

/**
 * A line from your coach (SPEC §7.4): the briefing's lead line and the parts it covers. Reading it
 * never starts a briefing, so Today costs nothing; opening Coach writes it.
 */
export function CoachCard({ briefing, failed }: { briefing: TodayBriefing | undefined; failed: boolean }) {
  const navigate = useNavigate();
  const output = briefing?.briefing;
  const ready = output?.status === 'READY';
  const alert = ready && (output?.alerts?.length ?? 0) > 0;
  const { headline, topics } = ready && !alert ? digest(output?.bodyMd) : { headline: null, topics: [] };
  let note: string | null = null;
  let action = 'Open the coach';
  if (!briefing)
    note = failed ? 'Couldn’t check for today’s briefing just now.' : 'Checking for today’s briefing…';
  else if (alert) {
    note = 'Your coach has spotted something worth a look today.';
    action = 'Read it in Coach';
  } else if (ready) {
    if (!headline) note = 'Your coach has written today’s briefing.';
    action = 'Read today’s briefing';
  } else if (briefing.availability !== 'AVAILABLE') {
    note = 'Your coach is paused for now.';
    action = 'See why';
  } else note = 'Not written yet. Your coach writes it when you open Coach.';

  return (
    <GlassCard className={styles.card} aria-labelledby="coach-card-title">
      <header className={styles.coachHead}>
        <span className={`${styles.coachBadge} ${alert ? styles.alertBadge : ''}`} aria-hidden>
          {alert ? <TriangleAlert /> : <Sparkles />}
        </span>
        <div className={styles.grow}>
          <p className="label">Your coach</p>
          <h2 id="coach-card-title">{alert ? 'A health note for you' : 'Today’s briefing'}</h2>
        </div>
        {ready && output?.finishedAt && (
          <span className="muted caption">{formatClock(output.finishedAt)}</span>
        )}
      </header>
      {headline ? (
        <p className={styles.callout}>
          <CoachMarkdown source={headline} inline />
        </p>
      ) : (
        <p className="muted">{note}</p>
      )}
      {topics.length > 0 && (
        <ul className={styles.topics} aria-label="What the briefing covers">
          {topics.map((topic) => (
            <li key={topic}>{topic}</li>
          ))}
        </ul>
      )}
      <button
        type="button"
        className={`${styles.cardLink} ${alert ? styles.alertLink : ''}`}
        onClick={() => void navigate('/coach')}
      >
        {action} <ArrowRight aria-hidden />
      </button>
    </GlassCard>
  );
}

// ---- Metrics --------------------------------------------------------------------------------

/** A tile's figure in the unit people read it in (the phone's tileFigure). */
export const tileFigure = figureOf;

function tileNote(tile: DayTile): string | null {
  const metric = tile.metric ?? '';
  const measurement = metric.startsWith('measurement.');
  if (measurement && tile.trend != null) return `smoothed trend ${oneDp(tile.trend)}`;
  if ((metric === 'workouts.count' || metric === 'runs.count') && tile.average7 != null) {
    return `${oneDp(tile.average7 * 7)} a week, last 7 days`;
  }
  if (metric === 'activity.activeMinutes' && tile.average7 != null)
    return `${whole(tile.average7 * 7)} a week, last 7 days`;
  if (!measurement && tile.average7 != null)
    return `7-day avg ${tileFigure(metric, tile.average7, tile.unit).value}`;
  return null;
}

/** How many days a tile's line looks back. */
export const TILE_LINE_DAYS = 30;

type Direction = 'up' | 'down' | 'flat';

/**
 * Which way a metric's line has gone over the tile's days: its least-squares slope, called flat when
 * the whole period moves it less than 1% of its level.
 */
export function lineDirection(trend: TrendResponse | undefined): Direction | null {
  const slope = trend?.slopePerWeek ?? trend?.change ?? null;
  const level = trend?.latest ?? null;
  if (slope == null) return null;
  const overPeriod = trend?.slopePerWeek != null ? (slope * TILE_LINE_DAYS) / 7 : slope;
  const scale = level == null || level === 0 ? 1 : Math.abs(level);
  if (Math.abs(overPeriod) < scale * 0.01) return 'flat';
  return overPeriod > 0 ? 'up' : 'down';
}

const DIRECTION_WORDS: Record<Direction, string> = { up: 'rising', down: 'falling', flat: 'steady' };

function DirectionMark({ direction }: { direction: Direction }) {
  const Icon = direction === 'up' ? TrendingUp : direction === 'down' ? TrendingDown : MoveRight;
  return (
    <span
      className={styles.tileDirection}
      title={`${DIRECTION_WORDS[direction]} over ${TILE_LINE_DAYS} days`}
    >
      <Icon aria-hidden />
      {DIRECTION_WORDS[direction]}
    </span>
  );
}

const readDay = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });

/**
 * Your metrics (FR-TRD-09): the day's figure for each chosen metric. A tile with no source, or one
 * that's ignored, is left off and stays in the layout (FR-MET-03); one that's late, or whose figure
 * looks wrong, gets the (!) (FR-MET-04, FR-MET-06).
 */
export function MetricsCard({
  tiles,
  loading,
  states,
  hub = 'Health Connect',
  date,
  isToday = true,
}: {
  tiles: DayTile[];
  loading: boolean;
  states?: Record<string, MetricStateView>;
  hub?: string;
  /** The day shown. Without it the tiles carry no line. */
  date?: string;
  isToday?: boolean;
}) {
  const shown = tiles.filter((tile) => isShown(states?.[tile.metric ?? '']));
  const lines = useTileLines(
    shown.map((tile) => tile.metric ?? ''),
    date,
  );
  const dayWord = isToday || !date ? 'Today' : readDay.format(new Date(`${date}T00:00:00`));
  return (
    <GlassCard className={`${styles.card} ${styles.wide}`} aria-labelledby="metrics-title">
      <header className={styles.cardHead}>
        <h2 id="metrics-title">Your metrics {isToday ? 'today' : `on ${dayWord}`}</h2>
        <span className="muted caption">
          {dayWord}’s figure · line and direction over the last {TILE_LINE_DAYS} days
        </span>
      </header>
      {loading && tiles.length === 0 ? (
        <p className="muted">Loading…</p>
      ) : shown.length === 0 && tiles.length > 0 ? (
        <p className="muted">
          None of these metrics are coming in. Settings, Devices shows what’s coming in.
        </p>
      ) : (
        <ul className={styles.tiles}>
          {shown.map((tile) => {
            const metric = tile.metric ?? '';
            const figure = tileFigure(metric, tile.value, tile.unit);
            const note = tileNote(tile);
            const view = states?.[metric];
            // The plausible range is in kg where the tile shows lb.
            const raw = tile.value == null ? null : tile.unit === 'lb' ? tile.value * KG_PER_LB : tile.value;
            const wrong = looksWrong(view, raw);
            const line = lines[metric];
            const direction = lineDirection(line);
            const measurement = metric.startsWith('measurement.');
            // A reading from before the day says when it was taken.
            const earlier = measurement && tile.readOn && date && tile.readOn < date ? tile.readOn : null;
            return (
              <li key={metric} className={styles.tile}>
                <p className={`label ${styles.tileLabel}`}>
                  <span>{tile.label}</span>
                  {view && (view.state === 'LATE' || wrong) && (
                    <MetricFlag
                      view={view}
                      hub={hub}
                      wrongFigure={wrong ? [figure.value, figure.unit].filter(Boolean).join(' ') : undefined}
                    />
                  )}
                </p>
                <p className={styles.tileFigure}>
                  {figure.value}
                  {figure.unit && <span className={styles.tileUnit}> {figure.unit}</span>}
                </p>
                {earlier && (
                  <p className="muted caption">latest, {readDay.format(new Date(`${earlier}T00:00:00`))}</p>
                )}
                {line && (
                  <Sparkline
                    values={(line.series ?? []).map((p) => (measurement ? (p.trend ?? p.value) : p.value))}
                    label={`${tile.label}, last ${TILE_LINE_DAYS} days`}
                  />
                )}
                <p className={`muted caption ${styles.tileNote}`}>
                  {note && <span>{note}</span>}
                  {direction && <DirectionMark direction={direction} />}
                </p>
              </li>
            );
          })}
        </ul>
      )}
    </GlassCard>
  );
}

/** Each tile's last days, read once every few minutes (the same reads as Trends). */
function useTileLines(
  metrics: string[],
  date: string | undefined,
): Record<string, TrendResponse | undefined> {
  const window = date
    ? `range:${isoDate(addDays(new Date(`${date}T00:00:00`), -(TILE_LINE_DAYS - 1)))}..${date}`
    : null;
  const lines = useTrends(metrics, window, 10 * 60_000);
  const byMetric: Record<string, TrendResponse | undefined> = {};
  metrics.forEach((metric, i) => {
    byMetric[metric] = lines[i]?.data;
  });
  return byMetric;
}

// ---- Things that stay on the phone ----------------------------------------------------------

/** The next gym session lives in Train, which the web doesn't have yet. */
export function SessionCard() {
  // INTEGRATION(M11): show the next session and link to /train once the Train slice lands.
  return null;
}
