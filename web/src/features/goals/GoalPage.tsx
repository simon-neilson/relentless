import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ChevronLeft, Pause, Play, Sparkles } from 'lucide-react';
import type { GoalProgress } from '../../api/types';
import { addDays, isoDate, parseIsoDate, today } from '../../lib/dates';
import { figureOf, figureText } from '../../lib/figures';
import { MISSING } from '../../lib/format';
import { usePanel } from '../../shell/panel';
import { useAskCoach } from '../coach/conversation';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { StatusChip } from '../../ui/StatusChip';
import { goalStatusWord, goalTone } from '../today/Cards';
import { useTrends } from '../trends/data';
import { pointsOf, type Series } from '../trends/series';
import { TrendChart } from '../trends/TrendChart';
import {
  useGoalLifecycle,
  useGoalPage,
  useGoalWeeks,
  VERDICT,
  weekPoints,
  weeksSpan,
  yearEarlier,
  type MovingFigure,
  figureMetric,
} from './data';
import { corridorOf, lands, projectionOf, type Projection } from './projection';
import styles from './Goals.module.css';

/** The ranges a goal's chart offers (FR-GOAL-16). */
type GoalRange = '30' | '91' | '182' | '365' | 'all';
const RANGES: { value: GoalRange; label: string }[] = [
  { value: '30', label: '1M' },
  { value: '91', label: '3M' },
  { value: '182', label: '6M' },
  { value: '365', label: '1Y' },
  { value: 'all', label: 'All' },
];

const shortDate = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * A goal's page at desk width (FR-GOAL-16, FR-WEB-14): the headline, chart and figures in the
 * content column, and What's moving with it and the coach's line beside them. Opening Log or Coach
 * puts the side panel there instead, and those move under the figures.
 */
export default function GoalPage() {
  const { id = '' } = useParams();
  const day = isoDate(today());
  const page = useGoalPage(id, day);
  const panel = usePanel();
  const askCoach = useAskCoach();
  const goal = page.data?.goal;
  const moving = page.data?.moving ?? [];

  if (page.isError) {
    return (
      <Page title="Goal" context={<BackToGoals />}>
        <p className="muted">This goal couldn’t be loaded.</p>
      </Page>
    );
  }
  if (!goal) {
    return (
      <Page title="Goal" context={<BackToGoals />}>
        <p className="muted">Loading…</p>
      </Page>
    );
  }
  const side = (
    <>
      <MovingWith figures={moving} />
      <CoachLine goal={goal} onAsk={() => askCoach(`How is my goal “${goal.name}” going?`)} />
    </>
  );
  return (
    <Page title={goal.name ?? 'Goal'} context={<BackToGoals />}>
      <div className={panel.open ? styles.single : styles.split}>
        <div className={styles.column}>
          <Headline goal={goal} />
          {goal.metric && goal.kind !== 'HABIT' && <GoalChart goal={goal} />}
          <Figures goal={goal} />
          {panel.open && side}
        </div>
        {!panel.open && (
          <aside className={styles.column} aria-label="Beside this goal">
            {side}
          </aside>
        )}
      </div>
    </Page>
  );
}

function BackToGoals() {
  return (
    <Link to="/goals" className={styles.back}>
      <ChevronLeft aria-hidden />
      Goals
    </Link>
  );
}

function Headline({ goal }: { goal: GoalProgress }) {
  const figure = figureOf(figureMetric(goal.metric), goal.value, goal.unit);
  return (
    <GlassCard hero aria-label="Where it stands">
      <p className={styles.hero} data-testid="goal-figure">
        {figure.value}
        {figure.unit && <span className="muted"> {figure.unit}</span>}
      </p>
      {goal.target != null && (
        <p className="muted">Target {figureText(figureMetric(goal.metric), goal.target, goal.unit)}</p>
      )}
      <div className={styles.chips}>
        <StatusChip tone={goalTone(goal.status)} severity={goal.severity ?? 0}>
          {goalStatusWord(goal)}
        </StatusChip>
        {goal.status === 'PAUSED' && goal.pausedOn && (
          <span className="muted">Paused since {shortDate.format(parseIsoDate(goal.pausedOn)!)}</span>
        )}
      </div>
      {goal.summary && <p>{goal.summary}</p>}
    </GlassCard>
  );
}

function GoalChart({ goal }: { goal: GoalProgress }) {
  const [range, setRange] = useState<GoalRange>('91');
  const [pinned, setPinned] = useState<string | null>(null);
  const end = today();
  const start = range === 'all' ? null : addDays(end, -(Number(range) - 1));
  const window = start ? `range:${isoDate(start)}..${isoDate(end)}` : 'all';
  const metric = goal.metric!;
  const { series: line, from, to, unit } = useGoalSeries(goal, window, start, end);
  const points = line.points;
  // The rate shown, carried on to the goal's date when the range reaches it (Simon, 5 Dec 2026).
  const flipped = metric === 'energy.balance';
  const projection = flipped ? null : projectionOf(goal, points, range === 'all' ? null : Number(range));
  const series: Series[] = [line];
  return (
    <GlassCard aria-label="Chart">
      <div className={styles.chartControls}>
        <Segmented label="Range" size="small" segments={RANGES} value={range} onChange={setRange} />
        <span className="muted">Faint line: the same {line.weekBars ? 'weeks' : 'days'} a year earlier</span>
      </div>
      <TrendChart
        series={series}
        from={from}
        to={projection?.reachesDate ? projection.to : to}
        pinned={pinned}
        onPin={setPinned}
        goal={
          flipped
            ? undefined
            : {
                target: goal.target,
                corridor: corridorOf(goal),
                projection,
                projectionLabel: projection ? `${figure(projection.toValue)} at this rate` : undefined,
              }
        }
      />
      {projection && <AtThisRate goal={goal} unit={unit} projection={projection} />}
    </GlassCard>
  );
}

/**
 * A goal chart's figures over a window (FR-GOAL-16), with the same span a year earlier: a weekly
 * goal's weeks as the server counts them, drawn as bars, or the metric's days for any other goal.
 */
function useGoalSeries(goal: GoalProgress, window: string, start: Date | null, end: Date) {
  const metric = goal.metric!;
  const weekId = goal.cadence === 'WEEKLY' && goal.id ? goal.id : null;
  const [trend] = useTrends([metric], weekId ? null : window);
  const weeks = useGoalWeeks(weekId, isoDate(end), window);
  const points = weekId ? weekPoints(weeks.data) : pointsOf(trend?.data);
  const loaded = weekId ? weeksSpan(points) : trend?.data?.window;
  const { from, to, earlier } = spanOf(loaded, start, end);
  const [before] = useTrends([metric], weekId ? null : earlier);
  const weeksBefore = useGoalWeeks(weekId, isoDate(end), earlier);
  const shift = Math.round(
    (from.getTime() - new Date(from.getFullYear() - 1, from.getMonth(), from.getDate()).getTime()) /
      86_400_000,
  );
  const previous = weekId ? weekPoints(weeksBefore.data, shift) : pointsOf(before?.data, shift);
  const unit = trend?.data?.unit ?? goal.unit ?? null;
  const series: Series = {
    metric,
    slot: 0,
    label: seriesLabel(goal, trend?.data?.label, weekId != null),
    unit,
    points,
    previous: earlier ? previous : undefined,
    weekBars: weekId != null,
  };
  return { series, from, to, unit };
}

/** The days a goal's chart covers, as loaded or as asked, and the same days a year earlier. */
function spanOf(loaded: { from?: string; to?: string } | undefined, start: Date | null, end: Date) {
  const from = parseIsoDate(loaded?.from) ?? start ?? addDays(end, -89);
  const to = parseIsoDate(loaded?.to) ?? end;
  const earlier = loaded?.from && loaded.to ? yearEarlier(loaded.from, loaded.to) : null;
  return { from, to, earlier };
}

/** What a goal's line is called: the trend's label, or the goal's name each week. */
function seriesLabel(goal: GoalProgress, trendLabel: string | null | undefined, weekly: boolean): string {
  const name = goal.name ?? goal.metric ?? '';
  return weekly ? `${name}, each week` : (trendLabel ?? name);
}

/** The rate shown in words, with where it lands on the goal's date when the chart reaches it. */
function AtThisRate({
  goal,
  unit,
  projection: p,
}: {
  goal: GoalProgress;
  unit: string | null;
  projection: Projection;
}) {
  const rate = `${signed(p.perWeek)}${unit ? ` ${unit}` : ''} a week`;
  const due = parseIsoDate(goal.due);
  const target = goal.target;
  const start = goal.start ?? goal.value;
  let words: string;
  if (!p.reachesDate) {
    words = `Over the days shown: ${rate}. Pick a longer range to see where this rate lands${due ? ` by ${dayMonth.format(due)}` : ''}.`;
  } else {
    words = `At your rate over the days shown (${rate}), you’d be at ${figure(p.toValue, unit)} on ${dayMonth.format(p.to)}.`;
    if (target != null && start != null) {
      words += lands(p, target, start)
        ? ' That reaches your target.'
        : ` That’s ${figure(Math.abs(p.toValue - target), unit)} short.${
            goal.neededPerWeek != null
              ? ` It takes ${signed(goal.neededPerWeek)}${unit ? ` ${unit}` : ''} a week from here.`
              : ''
          }`;
    }
  }
  return (
    <p className={styles.atThisRate} data-testid="at-this-rate">
      {words}
    </p>
  );
}

const dayMonth = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

/** A figure as the goal's chart gives it: whole numbers from 100 up, one decimal place below. */
function figure(n: number, unit: string | null = null): string {
  const text = (Math.abs(n) >= 100 ? Math.round(n).toLocaleString('en-AU') : n.toFixed(1)).replace('-', '−');
  return unit ? `${text} ${unit}` : text;
}

/** A rate with its sign, to two places: +0.04, −0.27. */
function signed(n: number): string {
  const text = Math.abs(n).toFixed(2);
  return n < 0 ? `−${text}` : `+${text}`;
}

function Figures({ goal }: { goal: GoalProgress }) {
  const metric = figureMetric(goal.metric);
  const rows: [string, string][] = [];
  if (goal.start != null) rows.push(['Started at', figureText(metric, goal.start, goal.unit)]);
  if (goal.expected != null)
    rows.push(['Where the pace has it today', figureText(metric, goal.expected, goal.unit)]);
  if (goal.due) rows.push(['By', shortDate.format(parseIsoDate(goal.due)!)]);
  if (goal.neededPerWeek != null)
    rows.push(['Needed each week', figureText(metric, goal.neededPerWeek, goal.unit)]);
  if (goal.kind === 'HABIT' || (goal.streak ?? 0) > 0) rows.push(['Streak', String(goal.streak ?? 0)]);
  if (rows.length === 0) return null;
  return (
    <GlassCard aria-labelledby="goal-figures">
      <h2 id="goal-figures" className="label">
        Figures
      </h2>
      <dl className={styles.figures}>
        {rows.map(([term, value]) => (
          <div key={term}>
            <dt className="muted">{term}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </GlassCard>
  );
}

/** What's moving with the goal (FR-GOAL-17): each figure, lately against usual, with its verdict. */
export function MovingWith({ figures }: { figures: MovingFigure[] }) {
  return (
    <GlassCard aria-labelledby="goal-moving">
      <h2 id="goal-moving" className="label">
        What’s moving with it
      </h2>
      {figures.length === 0 ? (
        <p className="muted">
          Nothing to compare yet. A few weeks of your figures will show what moves with it.
        </p>
      ) : (
        <ul className={styles.moving}>
          {figures.map((f) => (
            <li key={f.metric}>
              <span>{f.label}</span>
              <span className="muted">
                {figureText(f.metric ?? '', f.recent, f.unit || null)} lately, usually{' '}
                {figureText(f.metric ?? '', f.usual, f.unit || null)}
              </span>
              <StatusChip tone={f.verdict === 'HELPING' ? 'good' : f.verdict === 'WATCH' ? 'warn' : 'muted'}>
                {VERDICT[f.verdict ?? ''] ?? MISSING}
              </StatusChip>
            </li>
          ))}
        </ul>
      )}
    </GlassCard>
  );
}

function CoachLine({ goal, onAsk }: { goal: GoalProgress; onAsk: () => void }) {
  const lifecycle = useGoalLifecycle();
  const paused = goal.status === 'PAUSED';
  return (
    <GlassCard aria-label="The coach">
      <div className={styles.actions}>
        <Button variant="primary" icon={<Sparkles aria-hidden />} onClick={onAsk}>
          Ask about this goal
        </Button>
        <Button
          icon={paused ? <Play aria-hidden /> : <Pause aria-hidden />}
          disabled={lifecycle.isPending}
          onClick={() => lifecycle.mutate({ id: goal.id!, action: paused ? 'RESUME' : 'PAUSE' })}
        >
          {paused ? 'Resume' : 'Pause'}
        </Button>
        {paused && goal.due && (
          // Moves its date and open milestones back by the days it was paused (FR-GOAL-22).
          <Button
            variant="ghost"
            disabled={lifecycle.isPending}
            onClick={() => lifecycle.mutate({ id: goal.id!, action: 'RESUME', shift: true })}
          >
            Resume and move the dates back
          </Button>
        )}
      </div>
      {lifecycle.isError && <p className="muted">That didn’t go through. Try again.</p>}
    </GlassCard>
  );
}
