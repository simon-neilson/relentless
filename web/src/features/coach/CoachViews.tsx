import { useEffect, useRef } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { RefreshCw, Sparkles, TriangleAlert } from 'lucide-react';
import type { CoachOutput, MedicalAlert } from '../../api/types';
import { formatClock } from '../../lib/dates';
import { IconButton } from '../../ui/IconButton';
import { CoachMarkdown } from './CoachMarkdown';
import { briefingKey, useTodaysBriefing } from './data';
import { coachStream, phaseInWords, type CoachProblem } from './stream';
import { useCoachRun, type CoachRun } from './useCoachRun';
import styles from './CoachViews.module.css';

// Pieces of the coach shared by its pages (WEB.md §4 "Coach"): today's briefing, a run as it's
// written, an output and a warning sign.

/** How old an output is, in words, once the server says it's old (its `staleAt`). */
export function ageInWords(finishedAt: string, now: Date): string {
  const hours = Math.floor((now.getTime() - new Date(finishedAt).getTime()) / 3_600_000);
  if (hours < 1) return 'under an hour old';
  if (hours < 48) return hours === 1 ? 'an hour old' : `${hours} hours old`;
  return `${Math.floor(hours / 24)} days old`;
}

/** When it was written, and how old it is once it's old (the coach.staleAfterHours setting). */
function WrittenAt({ output }: { output: CoachOutput }) {
  const now = new Date();
  const stale = output.staleAt != null && now >= new Date(output.staleAt);
  const time = formatClock(output.finishedAt!);
  return (
    <span className={stale ? `caption ${styles.stale}` : 'muted caption'}>
      {stale ? `${time} · ${ageInWords(output.finishedAt!, now)}` : time}
    </span>
  );
}

/**
 * Today's briefing. Opening it writes it if it isn't written yet, as opening Coach does on the
 * phone (FR-COACH-01).
 */
export function Briefing() {
  const client = useQueryClient();
  const today = useTodaysBriefing();
  const { run, start } = useCoachRun(() => void client.invalidateQueries({ queryKey: briefingKey }));
  const asked = useRef(false);
  const write = (regenerate: boolean) =>
    start((signal) =>
      coachStream('/api/v1/briefings/today', {
        query: regenerate ? { regenerate: 'true' } : undefined,
        signal,
      }),
    );

  const state = today.data;
  const briefing = state?.briefing;
  const shouldWrite = state?.availability === 'AVAILABLE' && !briefing;
  useEffect(() => {
    if (shouldWrite && !asked.current) {
      asked.current = true;
      void write(false);
    }
  });

  // Being written elsewhere (the phone, another tab): look again shortly.
  const generatingElsewhere = briefing?.status === 'GENERATING' && !run.running;
  useEffect(() => {
    if (!generatingElsewhere) return;
    const timer = window.setTimeout(() => void today.refetch(), 5000);
    return () => window.clearTimeout(timer);
  }, [generatingElsewhere, today]);

  const ready = briefing?.status === 'READY' ? briefing : null;
  return (
    <section className={styles.section} aria-labelledby="briefing-title">
      <header className={styles.head}>
        <span className={styles.badge} aria-hidden>
          <Sparkles />
        </span>
        <div className={styles.titles}>
          <p className="label">Your coach</p>
          <h2 id="briefing-title">Today’s briefing</h2>
        </div>
        {ready?.finishedAt && <WrittenAt output={ready} />}
        {state?.availability === 'AVAILABLE' && ready && (
          <IconButton label="Write again" onClick={() => void write(true)} disabled={run.running}>
            <RefreshCw aria-hidden />
          </IconButton>
        )}
      </header>
      {today.isError && <p className="muted">Couldn’t check for today’s briefing just now.</p>}
      {state?.availability === 'AI_CONSENT_NEEDED' && (
        <p className="muted">
          Your coach needs your agreement to AI processing before it can write anything. You can give it in
          the app.
        </p>
      )}
      {state?.availability === 'BUDGET_PAUSED' && (
        <p className="muted">
          This month’s AI budget is used up, so your coach is paused until{' '}
          {state.budget?.resetsOn ?? 'next month'}. You can raise the budget in Settings.
        </p>
      )}
      {run.running || run.problem || run.failure ? (
        <RunView run={run} />
      ) : ready ? (
        <Output output={ready} />
      ) : briefing?.status === 'GENERATING' ? (
        <p className="muted">Your coach is writing today’s briefing…</p>
      ) : briefing?.status === 'FAILED' ? (
        <p className="muted">Your coach couldn’t finish this. Try again.</p>
      ) : today.isPending ? (
        <p className="muted">Checking for today’s briefing…</p>
      ) : null}
    </section>
  );
}

export function RunView({ run }: { run: CoachRun }) {
  if (run.problem) return <p className="muted">{problemInWords(run.problem)}</p>;
  if (run.failure) return <p className="muted">Your coach couldn’t finish this. Try again.</p>;
  return (
    <div aria-live="polite" aria-busy={run.running}>
      {run.text ? <CoachMarkdown source={run.text} /> : null}
      {run.running && <p className={`muted ${styles.phase}`}>{phaseInWords(run.phase)}</p>}
    </div>
  );
}

export function Output({ output }: { output: CoachOutput }) {
  return (
    <div>
      {(output.alerts ?? []).map((alert, index) => (
        <AlertCard key={index} alert={alert} />
      ))}
      <CoachMarkdown source={output.bodyMd ?? ''} />
    </div>
  );
}

export function AlertCard({ alert }: { alert: MedicalAlert }) {
  const urgent = alert.level === 'URGENT';
  return (
    <div className={`${styles.alert} ${urgent ? styles.urgent : ''}`} role="note">
      <p className={styles.alertTitle}>
        <TriangleAlert aria-hidden /> {urgent ? 'Get medical help' : 'See a doctor soon'}
      </p>
      {alert.signs && <p>{alert.signs}</p>}
      {alert.advice && <p className={styles.advice}>{alert.advice}</p>}
      {alert.careLine && <p className={styles.careLine}>{alert.careLine}</p>}
    </div>
  );
}

function problemInWords(problem: CoachProblem): string {
  switch (problem.code) {
    case 'AI_CONSENT_NEEDED':
      return 'Your coach needs your agreement to AI processing first. You can give it in the app.';
    case 'BUDGET_PAUSED':
      return 'This month’s AI budget is used up, so your coach is paused. You can raise the budget in Settings.';
    case 'ALREADY_GENERATING':
      return 'Your coach is already writing this. It’ll show here when it’s done.';
    case 'OFFLINE':
      return 'Couldn’t reach Relentless. Check the connection and try again.';
    default:
      return 'Your coach couldn’t finish this. Try again.';
  }
}
