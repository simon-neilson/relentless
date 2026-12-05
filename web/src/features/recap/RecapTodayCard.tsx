import { Link } from 'react-router';
import { ChevronRight } from 'lucide-react';
import { GlassCard } from '../../ui/GlassCard';
import { momentText, showsOnToday, useWeekRecap, verdict, weekDates } from './data';
import { WeekRing } from './RecapPictures';
import styles from './Recap.module.css';

/**
 * Today's Your week card (FR-COACH-11, FR-WEB-16): for the first days of a week, a small goal
 * ring, the week's dates, the verdict and the best moment. Nothing shows while it loads, if it
 * can't, or when last week has no story.
 */
export function RecapTodayCard({ className }: { className?: string }) {
  const recap = useWeekRecap().data;
  if (!recap || !showsOnToday(recap)) return null;
  const moment = recap.moments?.[0];
  return (
    <GlassCard hero className={className}>
      <Link to={`/your-week?start=${recap.weekStart}`} className={styles.today}>
        <WeekRing statuses={(recap.goals ?? []).map((g) => g.status)} size={64} stroke={8} />
        <div>
          <p className="label">Your week · {weekDates(recap.weekStart, recap.weekEnd)}</p>
          <p className={styles.todayVerdict}>{verdict(recap)}</p>
          {moment && <p className="muted caption">{momentText(moment)}</p>}
        </div>
        <ChevronRight aria-hidden />
      </Link>
    </GlassCard>
  );
}

/** Whether Today shows the Your week card now. */
export function useRecapOnToday(): boolean {
  return showsOnToday(useWeekRecap().data);
}
