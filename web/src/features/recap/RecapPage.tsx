import { useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import {
  ChevronLeft,
  ChevronRight,
  CircleCheck,
  CircleDashed,
  CircleMinus,
  Flame,
  Share2,
  Sparkles,
} from 'lucide-react';
import type { RecapGoal, WeekRecap } from '../../api/types';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { Page } from '../../ui/Page';
import { change, whole } from '../../lib/format';
import { sessionIcon } from '../../ui/sessionIcons';
import {
  againstUsual,
  amount,
  duration,
  goalFigure,
  momentText,
  nextText,
  statusWord,
  streakText,
  tone,
  useRecapWeeks,
  useWeekRecap,
  verdict,
  weekDates,
} from './data';
import { DayBars, DayDots, LevelLine, WeekRing } from './RecapPictures';
import { ShareDialog } from './ShareDialog';
import type { ShareWhich } from './share';
import styles from './Recap.module.css';

/**
 * Your week at a desk (FR-WEB-16): the week's story as one page rather than cards to tap
 * through. The verdict across the top, with the weeks before and after and the coach's review
 * beside it, then every card in a grid, all at once, with no timer. Earlier weeks run down the side.
 */
export default function RecapPage() {
  const [params] = useSearchParams();
  const start = params.get('start');
  const recap = useWeekRecap(start);
  const weeks = useRecapWeeks();
  const value = recap.data;
  const title = value ? `Your week · ${weekDates(value.weekStart, value.weekEnd)}` : 'Your week';

  return (
    <Page
      title={title}
      context={
        value && (
          <>
            {value.previousStart && (
              <Link
                to={`/your-week?start=${value.previousStart}`}
                className={styles.step}
                aria-label="The week before"
              >
                <ChevronLeft aria-hidden />
              </Link>
            )}
            {value.nextStart && (
              <Link
                to={`/your-week?start=${value.nextStart}`}
                className={styles.step}
                aria-label="The week after"
              >
                <ChevronRight aria-hidden />
              </Link>
            )}
          </>
        )
      }
    >
      <div className={styles.layout}>
        <div>
          {recap.isError && <p className="muted">Your week couldn’t load just now.</p>}
          {value && !value.hasStory && (
            <p className="muted">
              There’s no story for this week yet. A week needs a few days of data, or a goal to judge.
            </p>
          )}
          {value?.hasStory && <Story recap={value} />}
        </div>
        <aside className={styles.side} aria-label="Earlier weeks">
          <GlassCard>
            <p className="label">Earlier weeks</p>
            {weeks.data?.length === 0 && <p className="muted caption">No weeks with a story yet.</p>}
            <ul className={styles.weeks}>
              {(weeks.data ?? []).map((w) => (
                <li key={w.weekStart}>
                  <Link
                    to={`/your-week?start=${w.weekStart}`}
                    aria-current={w.weekStart === value?.weekStart ? 'page' : undefined}
                  >
                    <span>{weekDates(w.weekStart, w.weekEnd)}</span>
                    <span className="muted caption">
                      {w.daysWithData === 1 ? '1 day' : `${w.daysWithData ?? 0} days`} with data
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          </GlassCard>
        </aside>
      </div>
    </Page>
  );
}

/** A panel's label, with Share beside it (FR-COACH-12). */
function PanelHead({ label, onShare }: { label: string; onShare: () => void }) {
  return (
    <div className={styles.panelHead}>
      <p className="label">{label}</p>
      <IconButton label="Share this card" onClick={onShare}>
        <Share2 aria-hidden />
      </IconButton>
    </div>
  );
}

function Story({ recap }: { recap: WeekRecap }) {
  const [sharing, setSharing] = useState<ShareWhich | null>(null);
  const goals = recap.goals ?? [];
  const moments = recap.moments ?? [];
  const figures = recap.figures ?? [];
  const sessions = recap.sessions;
  const food = recap.food;
  const noGoals = recap.next?.kind === 'SET_GOALS';
  return (
    <>
      <GlassCard hero className={styles.hero}>
        <WeekRing statuses={goals.map((g) => g.status)} />
        <div>
          <PanelHead label="The week" onShare={() => setSharing('week')} />
          <p className={styles.verdict}>{verdict(recap)}</p>
          {(recap.moreGoals ?? 0) > 0 && (
            <p className="muted caption">
              and {recap.moreGoals === 1 ? '1 more goal' : `${recap.moreGoals} more goals`} in Goals
            </p>
          )}
          <p className={styles.next}>{nextText(recap.next)}</p>
          <div className={styles.actions}>
            <Link to={noGoals ? '/you/coach' : '/coach/weekly'} className={styles.primary}>
              {noGoals ? 'Set goals' : 'Read your coach’s review'}
            </Link>
          </div>
        </div>
      </GlassCard>
      <div className={styles.grid}>
        {goals.map((g) => (
          <GoalPanel key={g.id} goal={g} onShare={() => setSharing({ goal: g.id ?? '' })} />
        ))}
        {moments.length > 0 && (
          <GlassCard className={`${styles.panel} ${styles.moments}`}>
            <PanelHead label="Moments" onShare={() => setSharing('moments')} />
            <p className={styles.momentHero}>
              <Sparkles aria-hidden /> {momentText(moments[0]!)}
            </p>
            <ul className={styles.lines}>
              {moments.slice(1).map((m, i) => (
                <li key={i}>{momentText(m)}</li>
              ))}
            </ul>
          </GlassCard>
        )}
        {sessions && (sessions.count ?? 0) > 0 && (
          <GlassCard className={`${styles.panel} ${styles.sessions}`}>
            <PanelHead label="Sessions" onShare={() => setSharing('sessions')} />
            <p className={styles.figure}>{sessions.count}</p>
            <p className={styles.sub}>
              {sessions.count === 1 ? 'session' : 'sessions'}, {duration(sessions.minutes)} in all
            </p>
            <ul className={styles.rows}>
              {(sessions.categories ?? []).map((c) => {
                const Icon = sessionIcon(c.icon);
                return (
                  <li key={c.key}>
                    <Icon aria-hidden />
                    <span>{c.name}</span>
                    <span className="muted">
                      {c.count} · {duration(c.minutes)}
                    </span>
                  </li>
                );
              })}
            </ul>
          </GlassCard>
        )}
        {figures.length > 0 && (
          <GlassCard className={`${styles.panel} ${styles.figures}`}>
            <PanelHead label="Your figures" onShare={() => setSharing('figures')} />
            <ul className={styles.rows}>
              {figures.map((f) => (
                <li key={f.metric}>
                  <span>
                    {f.name}
                    <br />
                    <span className="muted caption">{againstUsual(f.against, f.change, f.unit)}</span>
                  </span>
                  <span className={styles.rowFigure}>
                    {amount(f.average, f.unit)} {f.unit} a day
                  </span>
                </li>
              ))}
            </ul>
          </GlassCard>
        )}
        {food && (food.daysLogged ?? 0) > 0 && (
          <GlassCard className={styles.panel}>
            <PanelHead label="Food" onShare={() => setSharing('food')} />
            <p className={styles.figure}>{whole(food.averageKcal)}</p>
            <p className={styles.sub}>
              kcal a day, over the {food.daysLogged === 1 ? '1 day' : `${food.daysLogged} days`} you logged
            </p>
            <ul className={styles.lines}>
              {food.averageProtein != null && <li>{whole(food.averageProtein)} g protein a day</li>}
              {food.averageBalance != null && <li>{change(food.averageBalance, 0)} kcal balance a day</li>}
            </ul>
          </GlassCard>
        )}
      </div>
      {sharing && <ShareDialog recap={recap} which={sharing} onClose={() => setSharing(null)} />}
    </>
  );
}

function GoalPanel({ goal, onShare }: { goal: RecapGoal; onShare: () => void }) {
  const { hero, sub, line } = goalFigure(goal);
  const t = tone(goal.status);
  const streak = streakText(goal);
  const days = goal.days ?? [];
  const Icon = t === 'good' ? CircleCheck : t === 'soft' ? CircleDashed : CircleMinus;
  return (
    <GlassCard className={`${styles.panel} ${styles[`mood_${t}`]}`}>
      <PanelHead label={goal.name ?? ''} onShare={onShare} />
      <p className={styles.figure}>{hero}</p>
      <p className={styles.sub}>{sub}</p>
      {line && <p className="muted">{line}</p>}
      {goal.figure === 'DAYS_MET' && <DayBars days={days} target={goal.target} />}
      {goal.figure === 'WEEK_TOTAL' && <DayBars days={days} />}
      {goal.figure === 'DAYS_TICKED' && <DayDots days={days} />}
      {(goal.figure === 'CHANGE_BY_DATE' || goal.figure === 'CHANGE_ONGOING') && <LevelLine days={days} />}
      <div className={styles.chips}>
        <span className={`${styles.chip} ${styles[`chip_${t}`]}`}>
          <Icon aria-hidden /> {statusWord(goal.status)}
        </span>
        {streak && (
          <span className={styles.chip}>
            <Flame aria-hidden /> {streak}
          </span>
        )}
      </div>
    </GlassCard>
  );
}
