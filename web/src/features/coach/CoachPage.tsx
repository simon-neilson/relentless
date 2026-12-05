import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, NavLink, useLocation, useNavigate, useParams } from 'react-router';
import {
  CalendarRange,
  Check,
  Lightbulb,
  MessageCircleQuestion,
  PenLine,
  RefreshCw,
  Sparkles,
  X,
} from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import type { CoachOutput, CoachOutputSummary } from '../../api/types';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { diffLines, oneColumn, type Piece } from '../context/diff';
import { Briefing, Output, RunView } from './CoachViews';
import { AskConversation } from './conversation';
import { coachKeys, useOutput, useProposals, useQuestions, useReviews, type OutputKind } from './data';
import { coachStream } from './stream';
import { useCoachRun } from './useCoachRun';
import styles from './Coach.module.css';

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const yearFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });
const stamp = new Intl.DateTimeFormat('en-AU', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
});

/** A date as it reads in a list: the year only when it isn't this year. */
export function shortDate(iso: string | null | undefined, now = new Date()): string {
  if (!iso) return '';
  const date = new Date(iso.length === 10 ? `${iso}T00:00:00` : iso);
  if (Number.isNaN(date.getTime())) return '';
  return (date.getFullYear() === now.getFullYear() ? dayFormat : yearFormat).format(date);
}

/** What a review or answer covers, in a line. */
export function periodText(
  output: Pick<CoachOutputSummary, 'task' | 'periodStart' | 'periodEnd' | 'startedAt'>,
) {
  if (output.task === 'weekly_review' && output.periodStart) {
    return `Week of ${shortDate(output.periodStart)}`;
  }
  return shortDate(output.periodStart ?? output.startedAt);
}

type View =
  | { kind: 'briefing' }
  | { kind: 'ask' }
  | { kind: 'weekly' }
  | { kind: 'suggestions' }
  | { kind: 'output'; of: OutputKind; id: string };

function viewOf(pathname: string, params: { kind?: string; id?: string }): View {
  if (params.id && (params.kind === 'reviews' || params.kind === 'questions')) {
    return { kind: 'output', of: params.kind, id: params.id };
  }
  if (pathname.endsWith('/ask')) return { kind: 'ask' };
  if (pathname.endsWith('/weekly')) return { kind: 'weekly' };
  if (pathname.endsWith('/suggestions')) return { kind: 'suggestions' };
  return { kind: 'briefing' };
}

/**
 * Coach on the desk (WEB.md §4, "Everything else"; SPEC §7.4): today's briefing, the weekly and
 * session reviews and your questions in a list on the left, the one chosen on the right at reading
 * width. You ask from here or carry on from an answer, write last week's review, and decide on the
 * changes the coach has suggested to what it knows about you.
 */
export default function CoachPage() {
  const location = useLocation();
  const view = viewOf(location.pathname, useParams());
  const reviews = useReviews();
  const questions = useQuestions();
  const proposals = useProposals();
  const weekly = (reviews.data ?? []).filter((r) => r.task === 'weekly_review');
  const sessions = (reviews.data ?? []).filter((r) => r.task === 'session_review');
  const pending = proposals.data?.length ?? 0;

  return (
    <Page title="Coach">
      <div className={styles.layout}>
        <nav className={styles.list} aria-label="From your coach">
          <ul className={styles.items}>
            <li>
              <NavLink to="/coach" end className={styles.item}>
                <span className={styles.itemTitle}>Today’s briefing</span>
              </NavLink>
            </li>
            <li>
              <NavLink to="/coach/ask" className={styles.item}>
                <span className={styles.itemTitle}>
                  <MessageCircleQuestion aria-hidden /> Ask your coach
                </span>
              </NavLink>
            </li>
            <li>
              <NavLink to="/your-week" className={styles.item}>
                <span className={styles.itemTitle}>
                  <Sparkles aria-hidden /> Your week
                </span>
                <span className="muted caption">Each week told in a few cards, and earlier weeks</span>
              </NavLink>
            </li>
            {pending > 0 && (
              <li>
                <NavLink to="/coach/suggestions" className={styles.item}>
                  <span className={styles.itemTitle}>
                    <Lightbulb aria-hidden /> Suggested changes
                  </span>
                  <span className="muted caption">
                    {pending === 1 ? '1 waiting for you' : `${pending} waiting for you`}
                  </span>
                </NavLink>
              </li>
            )}
          </ul>
          <Group
            title="Weekly reviews"
            items={weekly}
            of="reviews"
            loading={reviews.isPending}
            failed={reviews.isError}
            empty="None yet."
            action={
              <Link to="/coach/weekly" className={styles.groupAction}>
                <PenLine aria-hidden /> Write last week’s
              </Link>
            }
          />
          {sessions.length > 0 && <Group title="Session reviews" items={sessions} of="reviews" />}
          <Group
            title="Your questions"
            items={questions.data ?? []}
            of="questions"
            loading={questions.isPending}
            failed={questions.isError}
            empty="Nothing asked yet."
          />
        </nav>
        <main className={styles.main}>
          {view.kind === 'briefing' && (
            <GlassCard className={styles.card}>
              <Briefing />
            </GlassCard>
          )}
          {view.kind === 'ask' && <AskConversation />}
          {view.kind === 'weekly' && <WeeklyView />}
          {view.kind === 'suggestions' && <SuggestionsView />}
          {view.kind === 'output' && <OutputView key={view.id} of={view.of} id={view.id} />}
        </main>
      </div>
    </Page>
  );
}

function Group({
  title,
  items,
  of,
  loading,
  failed,
  empty,
  action,
}: {
  title: string;
  items: CoachOutputSummary[];
  of: OutputKind;
  loading?: boolean;
  failed?: boolean;
  empty?: string;
  action?: ReactNode;
}) {
  return (
    <section className={styles.group} aria-label={title}>
      <div className={styles.groupHead}>
        <h2 className="label">{title}</h2>
        {action}
      </div>
      {loading && <p className={`muted caption ${styles.groupNote}`}>Loading…</p>}
      {failed && <p className={`muted caption ${styles.groupNote}`}>Couldn’t load these.</p>}
      {!loading && !failed && items.length === 0 && empty && (
        <p className={`muted caption ${styles.groupNote}`}>{empty}</p>
      )}
      <ul className={styles.items}>
        {items.map((item) => (
          <li key={item.id}>
            <NavLink to={`/coach/${of}/${item.id}`} className={styles.item}>
              <span className={styles.itemTitle}>{item.title || 'Untitled'}</span>
              <span className="muted caption">
                {periodText(item)}
                {item.hasAlert && <span className={styles.alertDot}> · A warning sign</span>}
              </span>
            </NavLink>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** A review or an answer, with what can be done next: write it again, or ask a follow-up. */
function OutputView({ of, id }: { of: OutputKind; id: string }) {
  const output = useOutput(of, id);
  const client = useQueryClient();
  const { run, start } = useCoachRun(() => {
    void client.invalidateQueries({ queryKey: coachKeys.output(of, id) });
    void client.invalidateQueries({ queryKey: coachKeys.reviews });
  });
  const shown = output.data;

  if (output.isPending) return <p className="muted">Loading…</p>;
  if (output.isError || !shown) {
    return (
      <GlassCard className={styles.card}>
        <p className="muted">
          {output.error instanceof ApiError && output.error.status === 404
            ? 'That couldn’t be found.'
            : 'This couldn’t load just now.'}
        </p>
      </GlassCard>
    );
  }

  const weekly = shown.task === 'weekly_review';
  const rewrite = () =>
    start((signal) =>
      coachStream('/api/v1/reviews/weekly', {
        query: { regenerate: 'true', ...(shown.periodStart ? { weekStart: shown.periodStart } : {}) },
        signal,
      }),
    );

  return (
    <>
      <GlassCard className={styles.card}>
        <header className={styles.head}>
          <div className={styles.titles}>
            <p className="label">{TASK[shown.task ?? ''] ?? 'From your coach'}</p>
            <h2>{titleOf(shown)}</h2>
            <p className="muted caption">
              {[
                shown.task === 'weekly_review' ? null : periodText(shown),
                shown.finishedAt ? `written ${stamp.format(new Date(shown.finishedAt))}` : null,
              ]
                .filter(Boolean)
                .join(' · ')}
            </p>
          </div>
          {weekly && shown.status !== 'GENERATING' && (
            <Button icon={<RefreshCw aria-hidden />} disabled={run.running} onClick={() => void rewrite()}>
              Write again
            </Button>
          )}
        </header>
        {shown.question && <p className={styles.asked}>{shown.question}</p>}
        {run.running || run.problem || run.failure ? (
          <RunView run={run} />
        ) : shown.status === 'GENERATING' ? (
          <p className="muted">Your coach is still writing this…</p>
        ) : shown.status === 'FAILED' ? (
          <p className="muted">{shown.failure || 'Your coach couldn’t finish this.'}</p>
        ) : (
          <Output output={shown} />
        )}
      </GlassCard>
      {shown.task === 'ask' && shown.status === 'READY' && <AskView followUpOf={shown.id} />}
    </>
  );
}

const TASK: Record<string, string> = {
  weekly_review: 'Weekly review',
  session_review: 'Session review',
  ask: 'Your question',
  briefing: 'Briefing',
  post_log_feedback: 'After a log',
};

function titleOf(output: CoachOutput): string {
  switch (output.task) {
    case 'ask':
      return 'Your coach’s answer';
    case 'weekly_review':
      return output.periodStart ? `Week of ${shortDate(output.periodStart)}` : 'Weekly review';
    default:
      return TASK[output.task ?? ''] ?? 'From your coach';
  }
}

/** Carry on from an earlier answer (FR-COACH-05). The answer opens once written. */
function AskView({ followUpOf }: { followUpOf?: string }) {
  const navigate = useNavigate();
  const client = useQueryClient();
  const [question, setQuestion] = useState('');
  const [asked, setAsked] = useState<string | null>(null);
  const { run, start } = useCoachRun((output) => {
    void client.invalidateQueries({ queryKey: coachKeys.questions });
    if (output.id) void navigate(`/coach/questions/${output.id}`);
  });
  const input = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    if (!followUpOf) input.current?.focus();
  }, [followUpOf]);

  function submit(event: FormEvent) {
    event.preventDefault();
    const text = question.trim();
    if (!text || run.running) return;
    setAsked(text);
    setQuestion('');
    void start((signal) =>
      coachStream('/api/v1/coach/questions', {
        body: { question: text, followUpOf: followUpOf ?? null },
        signal,
      }),
    );
  }

  return (
    <GlassCard className={styles.card}>
      <form className={styles.askForm} onSubmit={submit}>
        <label htmlFor={followUpOf ? 'follow-up' : 'ask'} className={followUpOf ? 'label' : styles.askLabel}>
          {followUpOf ? 'Ask a follow-up' : 'Ask about your progress, food or training'}
        </label>
        <textarea
          id={followUpOf ? 'follow-up' : 'ask'}
          ref={input}
          rows={followUpOf ? 2 : 3}
          value={question}
          maxLength={2000}
          placeholder={followUpOf ? 'Carry on from this answer…' : 'Answers come from your own data.'}
          onChange={(event) => setQuestion(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && (event.metaKey || event.ctrlKey)) {
              event.preventDefault();
              event.currentTarget.form?.requestSubmit();
            }
          }}
        />
        <div className={styles.askActions}>
          <span className="muted caption">Ctrl or ⌘ Enter to send</span>
          <Button type="submit" variant="primary" disabled={!question.trim() || run.running}>
            Ask
          </Button>
        </div>
      </form>
      {asked && (run.running || run.problem || run.failure) && (
        <div className={styles.answer}>
          <p className={styles.asked}>{asked}</p>
          <RunView run={run} />
        </div>
      )}
    </GlassCard>
  );
}

/** Writes the review of the last full week (FR-COACH-04), then opens it. */
function WeeklyView() {
  const navigate = useNavigate();
  const client = useQueryClient();
  const started = useRef(false);
  const { run, start } = useCoachRun((output) => {
    void client.invalidateQueries({ queryKey: coachKeys.reviews });
    if (output.id) void navigate(`/coach/reviews/${output.id}`, { replace: true });
  });
  useEffect(() => {
    if (started.current) return;
    started.current = true;
    void start((signal) => coachStream('/api/v1/reviews/weekly', { signal }));
  }, [start]);
  return (
    <GlassCard className={styles.card}>
      <header className={styles.head}>
        <div className={styles.titles}>
          <p className="label">Weekly review</p>
          <h2>Last week</h2>
        </div>
        <CalendarRange aria-hidden className={styles.headIcon} />
      </header>
      <RunView run={run} />
    </GlassCard>
  );
}

/**
 * The changes the coach has suggested to what it knows about you (FR-CTX-08): each with its
 * reason and what would change, to accept or reject. Nothing changes until you accept.
 */
function SuggestionsView() {
  const proposals = useProposals();
  const list = proposals.data ?? [];
  if (proposals.isPending) return <p className="muted">Loading…</p>;
  if (proposals.isError) return <p className="muted">The suggested changes couldn’t load.</p>;
  if (!list.length) {
    return (
      <GlassCard className={styles.card}>
        <p className="muted">
          Nothing waiting. When your coach suggests a change to what it knows, it shows here.
        </p>
      </GlassCard>
    );
  }
  return (
    <div className={styles.suggestions}>
      {list.map((edit) => (
        <Suggestion key={edit.id} edit={edit} />
      ))}
    </div>
  );
}

type ContextEdit = NonNullable<ReturnType<typeof useProposals>['data']>[number];

function Suggestion({ edit }: { edit: ContextEdit }) {
  const client = useQueryClient();
  const [problem, setProblem] = useState<string | null>(null);
  const decide = useMutation({
    mutationFn: async (accept: boolean) => {
      const path = { params: { path: { id: edit.id! } } };
      if (accept) data(await api.POST('/api/v1/context/proposals/{id}/accept', { ...path, body: {} }));
      else data(await api.POST('/api/v1/context/proposals/{id}/reject', path));
    },
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: coachKeys.proposals });
      void client.invalidateQueries({ queryKey: ['context'] });
    },
    onError: (error) => setProblem(detailOf(error) ?? 'That didn’t go through. Try again.'),
  });
  // The section has changed since the coach wrote this, so accepting it would undo that change.
  const stale =
    edit.baseVersion != null && edit.currentVersion != null && edit.baseVersion !== edit.currentVersion;
  const lines = oneColumn(diffLines(edit.currentBodyMd ?? '', edit.proposedBodyMd ?? ''));
  return (
    <GlassCard className={styles.card}>
      <header className={styles.head}>
        <div className={styles.titles}>
          <p className="label">Suggested change</p>
          <h2>
            <Link to={`/you/coach/${edit.sectionId}`}>{edit.sectionTitle}</Link>
          </h2>
          {edit.createdAt && <p className="muted caption">{shortDate(edit.createdAt)}</p>}
        </div>
      </header>
      {edit.reason && <p>{edit.reason}</p>}
      <ol className={styles.diff} aria-label="What would change">
        {lines.map((line, index) => (
          <li key={index} className={styles[line.kind]}>
            <span className={styles.sign} aria-label={line.kind === 'same' ? undefined : line.kind}>
              {line.kind === 'added' ? '+' : line.kind === 'removed' ? '−' : ''}
            </span>
            <Pieces pieces={line.pieces} />
          </li>
        ))}
      </ol>
      {stale && (
        <p className="muted caption">
          This section has changed since your coach suggested this. Reject it, or make the change yourself in
          About you.
        </p>
      )}
      {problem && (
        <p className={styles.problem} role="alert">
          {problem}
        </p>
      )}
      <div className={styles.decide}>
        <Button icon={<X aria-hidden />} disabled={decide.isPending} onClick={() => decide.mutate(false)}>
          Reject
        </Button>
        <Button
          variant="primary"
          icon={<Check aria-hidden />}
          disabled={decide.isPending || stale}
          onClick={() => decide.mutate(true)}
        >
          Accept
        </Button>
      </div>
    </GlassCard>
  );
}

function detailOf(error: unknown): string | null {
  if (!(error instanceof ApiError)) return null;
  const detail = (error.body as { detail?: unknown } | null)?.detail;
  return typeof detail === 'string' ? detail : null;
}

function Pieces({ pieces }: { pieces: Piece[] }) {
  return (
    <span className={styles.lineText}>
      {pieces.map((piece, index) => (piece.changed ? <strong key={index}>{piece.text}</strong> : piece.text))}
      {pieces.every((p) => !p.text) && ' '}
    </span>
  );
}
