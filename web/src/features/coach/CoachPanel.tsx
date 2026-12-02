import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { ArrowUp, RefreshCw, Sparkles, TriangleAlert } from 'lucide-react';
import type { CoachOutput, MedicalAlert } from '../../api/types';
import { formatClock } from '../../lib/dates';
import { IconButton } from '../../ui/IconButton';
import { usePanel } from '../../shell/panel';
import { CoachMarkdown } from './CoachMarkdown';
import { briefingKey, useTodaysBriefing } from './data';
import { coachStream, phaseInWords, type CoachProblem } from './stream';
import { useCoachRun, type CoachRun } from './useCoachRun';
import styles from './CoachPanel.module.css';

/**
 * The coach beside any screen (WEB.md §3, FR-WEB-07): today's briefing, then questions and answers.
 * Opening it writes today's briefing if it isn't written yet, as opening Coach does on the phone
 * (FR-COACH-01). Answers live in memory for this visit only (FR-WEB-11).
 */
export default function CoachPanel() {
  return (
    <div className={styles.panel}>
      <div className={styles.scroll}>
        <Briefing />
        <Conversation />
      </div>
    </div>
  );
}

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
        {ready?.finishedAt && <span className="muted caption">{formatClock(ready.finishedAt)}</span>}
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

interface Turn {
  id: number;
  question: string;
  /** The answer before, which this carries on from. */
  followUpOf: string | null;
}

function Conversation() {
  const panel = usePanel();
  const [turns, setTurns] = useState<Turn[]>([]);
  const [draft, setDraft] = useState('');
  const lastAnswer = useRef<string | null>(null);
  const nextId = useRef(1);
  const end = useRef<HTMLDivElement>(null);

  // A question handed on from the Log is asked here, once.
  const handed = panel.coachQuestion;
  const [askedHanded, setAskedHanded] = useState(0);
  if (handed && handed.id !== askedHanded) {
    setAskedHanded(handed.id);
    setTurns((all) => [...all, { id: -handed.id, question: handed.text, followUpOf: null }]);
  }

  function submit(event?: FormEvent) {
    event?.preventDefault();
    const question = draft.trim();
    if (!question) return;
    const turn = { id: nextId.current++, question, followUpOf: lastAnswer.current };
    setTurns((all) => [...all, turn]);
    setDraft('');
    window.setTimeout(() => end.current?.scrollIntoView({ block: 'end' }), 0);
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  return (
    <>
      <section className={styles.section} aria-label="Questions and answers">
        {turns.length === 0 && (
          <p className="muted">Ask about your progress, food or training. Answers come from your own data.</p>
        )}
        {turns.map((turn) => (
          <Answer
            key={turn.id}
            question={turn.question}
            followUpOf={turn.followUpOf}
            onAnswered={(id) => (lastAnswer.current = id)}
          />
        ))}
        <div ref={end} />
      </section>
      <form className={styles.ask} onSubmit={submit}>
        <label htmlFor="coach-ask" className="visually-hidden">
          Ask your coach
        </label>
        <textarea
          id="coach-ask"
          rows={1}
          value={draft}
          maxLength={2000}
          placeholder="Ask your coach…"
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={onKeyDown}
        />
        <button type="submit" className={styles.send} aria-label="Send" disabled={!draft.trim()}>
          <ArrowUp aria-hidden />
        </button>
      </form>
    </>
  );
}

function Answer({
  question,
  followUpOf,
  onAnswered,
}: {
  question: string;
  followUpOf: string | null;
  onAnswered: (id: string) => void;
}) {
  const { run, start } = useCoachRun((output) => {
    if (output.id) onAnswered(output.id);
  });
  const started = useRef(false);
  useEffect(() => {
    if (started.current) return;
    started.current = true;
    void start((signal) =>
      coachStream('/api/v1/coach/questions', { body: { question, followUpOf }, signal }),
    );
  }, [question, followUpOf, start]);
  return (
    <article className={styles.turn}>
      <p className={styles.question}>{question}</p>
      {run.output ? <Output output={run.output} /> : <RunView run={run} />}
    </article>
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
