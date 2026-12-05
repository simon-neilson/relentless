import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { addDays, dayShareAt, formatDay, isoDate, parseIsoDate, today as todayOf } from '../../lib/dates';
import { isTyping } from '../../shell/useShortcuts';
import { IconButton } from '../../ui/IconButton';
import { Page } from '../../ui/Page';
import { SlowLoadNote } from '../../ui/SlowLoadNote';
import { useTodaysBriefing } from '../coach/data';
import { isHoldingSteady } from './budget';
import { GoalsToConfirmCard } from './GoalsToConfirmCard';
import { BudgetCard, CoachCard, EnergyCard, GoalsCard, MacrosCard, MetricsCard } from './Cards';
import {
  shownCards,
  todayMetrics,
  useDayEntries,
  useDayStats,
  useGoals,
  useTiles,
  useTodayLayout,
} from './data';
import { useMetricStates } from '../metrics/states';
import { RecapTodayCard } from '../recap/RecapTodayCard';
import { ComingUpCard } from './ComingUpCard';
import { Timeline } from './Timeline';
import styles from './Today.module.css';

/** Ticks once a minute, so figures that build up through the day stay current. */
function useMinute(): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 60_000);
    return () => window.clearInterval(timer);
  }, []);
  return now;
}

/**
 * Today on the desk (WEB.md §4): the phone's cards in your order, flowed into columns, with the
 * day's timeline in its own column on the right. `?day=` shows an earlier day.
 */
export default function TodayPage() {
  const [params, setParams] = useSearchParams();
  const now = useMinute();
  const current = todayOf(now);
  const asked = parseIsoDate(params.get('day'));
  const day = asked && asked < current ? asked : current;
  const isToday = day.getTime() === current.getTime();
  const date = isoDate(day);

  const go = (days: number) => {
    const next = addDays(day, days);
    if (next > current) return;
    setParams(next.getTime() === current.getTime() ? {} : { day: isoDate(next) });
  };

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.defaultPrevented || isTyping(event.target) || event.metaKey || event.ctrlKey || event.altKey)
        return;
      if (event.key === 'ArrowLeft') go(-1);
      if (event.key === 'ArrowRight') go(1);
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const layout = useTodayLayout();
  const stats = useDayStats(date);
  const entries = useDayEntries(date);
  const goals = useGoals(date);
  const metrics = todayMetrics(layout.data);
  const tiles = useTiles(date, metrics);
  // Where each tile's figure comes from, and whether it's arriving (FR-MET-03, FR-MET-04).
  const states = useMetricStates(metrics);
  const briefing = useTodaysBriefing();

  const cards = shownCards(layout.data);
  const allGoals = goals.data?.goals ?? [];
  const goalsShown = allGoals.filter(
    (goal) => goal.showOnToday !== false && !(goal.coveredBy && cards.includes(goal.coveredBy)),
  );
  const showGoals = goals.data && !(goalsShown.length === 0 && allGoals.length > 0);
  const value = stats.data;
  const holding = value ? isHoldingSteady(value, allGoals) : false;
  const share = value?.partial ? dayShareAt(day, now) : 1;

  const context = (
    <>
      <IconButton label="Previous day (←)" onClick={() => go(-1)}>
        <ChevronLeft aria-hidden />
      </IconButton>
      <IconButton label="Next day (→)" onClick={() => go(1)} disabled={isToday}>
        <ChevronRight aria-hidden />
      </IconButton>
      {isToday ? (
        <span className="muted">Today</span>
      ) : (
        <button type="button" className={styles.backToToday} onClick={() => setParams({})}>
          Back to today
        </button>
      )}
    </>
  );

  return (
    <Page title={formatDay(day)} context={context}>
      <div className={styles.today}>
        <div className={styles.cards}>
          {!value && <DayNotLoaded pending={stats.isPending} failed={stats.isError} />}
          {showGoals && (
            <GoalsCard key={date} goals={goalsShown} date={date} line={goals.data?.line} isToday={isToday} />
          )}
          {/* Goals suggested from About you, waiting for a tap (FR-TRD-16, D78). */}
          {isToday && <GoalsToConfirmCard date={date} />}
          {/* Dates from your calendars, never sessions (FR-SRC-08). */}
          {isToday && <ComingUpCard />}
          {cards.map((key) => {
            switch (key) {
              case 'budget':
                return value ? <BudgetCard key={key} day={value} holding={holding} /> : null;
              case 'energy':
                return value ? <EnergyCard key={key} day={value} share={share} holding={holding} /> : null;
              case 'macros':
                return value ? <MacrosCard key={key} day={value} /> : null;
              case 'recap':
                // Last week's story, for the first days of a week (FR-COACH-11).
                return isToday ? <RecapTodayCard key={key} /> : null;
              case 'coach':
                return isToday ? (
                  <CoachCard key={key} briefing={briefing.data} failed={briefing.isError} />
                ) : null;
              case 'metrics':
                return metrics.length > 0 ? (
                  <MetricsCard
                    key={key}
                    tiles={tiles.data?.tiles ?? []}
                    loading={tiles.isPending}
                    states={states.data?.byMetric}
                    hub={states.data?.hub}
                    date={date}
                    isToday={isToday}
                  />
                ) : null;
              default:
                return null;
            }
          })}
        </div>
        <div className={styles.side}>
          <Timeline
            entries={entries.data?.entries ?? []}
            failed={entries.isError}
            loading={entries.isPending}
          />
        </div>
      </div>
    </Page>
  );
}

/**
 * While the day's figures aren't there: after a quiet spell the server wakes first, so say so
 * rather than show nothing; and say when they couldn't be loaded.
 */
function DayNotLoaded({ pending, failed }: { pending: boolean; failed: boolean }) {
  if (pending) return <SlowLoadNote />;
  if (!failed) return null;
  return (
    <p className="muted">The day’s figures couldn’t be loaded. They’ll show once Relentless is reachable.</p>
  );
}
