import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Sparkles } from 'lucide-react';
import { CoachMarkdown } from '../coach/CoachMarkdown';
import { RunView } from '../coach/CoachPanel';
import type { PreviewMarker } from '../coach/markdown';
import { coachStream } from '../coach/stream';
import { useCoachRun } from '../coach/useCoachRun';
import { Button } from '../../ui/Button';
import {
  useDismissSuggestion,
  useWorkingSuggestions,
  type Explanation,
  type SettingChange,
  type WorkingSuggestion,
  type WorkingSuggestions,
} from './data';
import { settingValueText, WorkingPreview } from './WorkingPreview';
import styles from './Working.module.css';

/**
 * The coach on a figure's working: what it suggests changing, with a preview before anything
 * changes (FR-TRD-10), and answers to questions about the figure (FR-TRD-11).
 */
export function WorkingCoach({ explanation }: { explanation: Explanation }) {
  const figure = explanation.figure ?? '';
  const date = explanation.date;
  const [preview, setPreview] = useState<SettingChange | null>(null);
  return (
    <>
      {(explanation.settings?.length ?? 0) > 0 && (
        <Suggestions figure={figure} date={date} onPreview={setPreview} />
      )}
      <Ask figure={figure} date={date} onPreview={setPreview} />
      {preview && (
        <WorkingPreview figure={figure} date={date} change={preview} onClose={() => setPreview(null)} />
      )}
    </>
  );
}

function Suggestions({
  figure,
  date,
  onPreview,
}: {
  figure: string;
  date?: string;
  onPreview: (change: SettingChange) => void;
}) {
  const [opened, setOpened] = useState(false);
  const suggestions = useWorkingSuggestions(figure, date, opened);
  return (
    <section className={`${styles.section} ${styles.coachCard}`}>
      <p className={`label ${styles.coachHead}`}>
        <span className={styles.spark}>
          <Sparkles aria-hidden />
        </span>
        Coach suggests
      </p>
      <p className="muted caption">
        This figure is worked out with a few settings. Your coach can check whether they suit your data, and
        suggest a change if one would help. You preview it first, and nothing changes unless you apply it.
      </p>
      {!opened ? (
        <Button icon={<Sparkles aria-hidden />} onClick={() => setOpened(true)}>
          See what your coach suggests
        </Button>
      ) : suggestions.isError ? (
        <p className="muted">
          Your coach couldn’t look at this figure just now.{' '}
          <Button variant="ghost" onClick={() => void suggestions.refetch()}>
            Try again
          </Button>
        </p>
      ) : !suggestions.data ? (
        <p className="muted" aria-live="polite">
          Your coach is looking at this figure…
        </p>
      ) : (
        <Ready figure={figure} s={suggestions.data} onPreview={onPreview} />
      )}
    </section>
  );
}

function Ready({
  figure,
  s,
  onPreview,
}: {
  figure: string;
  s: WorkingSuggestions;
  onPreview: (change: SettingChange) => void;
}) {
  const dismiss = useDismissSuggestion(figure);
  if (s.status !== 'READY') {
    return (
      <p className={styles.note}>
        {s.status === 'OFF'
          ? 'Suggestions need AI processing turned on, in Data & privacy and AI settings.'
          : s.status === 'PAUSED'
            ? 'Suggestions are paused until your AI budget resets.'
            : 'Your coach couldn’t look at this figure just now.'}
      </p>
    );
  }
  const list = s.suggestions ?? [];
  const notes = s.notes ?? [];
  const change = (x: WorkingSuggestion): SettingChange => ({
    key: x.key ?? '',
    name: x.name ?? x.key ?? '',
    value: x.value,
    current: x.current,
    fromCoach: true,
  });
  return (
    <>
      {list.map((x) => (
        <div key={`${x.key}=${String(x.value)}`} className={styles.suggestion}>
          <p>
            <strong>{x.name ?? x.key}</strong>: {settingValueText(x.key ?? '', x.current)} →{' '}
            {settingValueText(x.key ?? '', x.value)}
          </p>
          {x.reason && <p className="muted caption">{x.reason}</p>}
          {x.figureNow != null && x.figureWith != null && (
            <p className="caption">
              Today’s figure: {Math.round(x.figureNow).toLocaleString('en-AU')} →{' '}
              {Math.round(x.figureWith).toLocaleString('en-AU')}
            </p>
          )}
          <div className={styles.previewButtons}>
            <Button variant="primary" onClick={() => onPreview(change(x))}>
              Preview
            </Button>
            <Button variant="ghost" disabled={dismiss.isPending} onClick={() => dismiss.mutate(x)}>
              Not now
            </Button>
          </div>
        </div>
      ))}
      {notes.map((note, i) => (
        <p key={i} className={styles.note}>
          {note}
        </p>
      ))}
      {list.length === 0 && notes.length === 0 && (
        <p className={styles.note}>{s.settingsLookRight ?? 'The settings look right for your data.'}</p>
      )}
      {list.length === 0 && notes.length > 0 && s.settingsLookRight && (
        <p className={styles.note}>{s.settingsLookRight}</p>
      )}
    </>
  );
}

const SUGGESTED = [
  'Why is it this number today?',
  'What would make it steadier?',
  'What can’t this figure tell me?',
];

interface Turn {
  id: number;
  question: string;
  followUpOf?: string;
}

/** Ask about this figure (FR-TRD-11): the coach answers from this working and the calculation's limits. */
function Ask({
  figure,
  date,
  onPreview,
}: {
  figure: string;
  date?: string;
  onPreview: (change: SettingChange) => void;
}) {
  const [turns, setTurns] = useState<Turn[]>([]);
  const [answers, setAnswers] = useState<Record<number, string>>({});
  const [busy, setBusy] = useState(false);
  const [draft, setDraft] = useState('');
  const ask = (question: string) => {
    const text = question.trim();
    if (!text || busy) return;
    const last = turns[turns.length - 1];
    setTurns([
      ...turns,
      { id: turns.length, question: text, followUpOf: last ? answers[last.id] : undefined },
    ]);
    setBusy(true);
    setDraft('');
  };
  const submit = (event: FormEvent) => {
    event.preventDefault();
    ask(draft);
  };
  return (
    <section className={`${styles.section} ${styles.coachCard}`} aria-label="Ask about this figure">
      <p className={`label ${styles.coachHead}`}>
        <span className={styles.spark}>
          <Sparkles aria-hidden />
        </span>
        Ask about this figure
      </p>
      <p className="muted caption">
        Your coach answers from this working and what the calculation can and can’t do. If it suggests
        changing a setting, you preview it first, and nothing changes unless you apply it.
      </p>
      {turns.length === 0 && (
        <div className={styles.chips}>
          {SUGGESTED.map((q) => (
            <button key={q} type="button" className={styles.askChip} onClick={() => ask(q)}>
              {q}
            </button>
          ))}
        </div>
      )}
      {turns.map((turn) => (
        <Answer
          key={turn.id}
          figure={figure}
          date={date}
          turn={turn}
          onPreview={onPreview}
          onDone={(id) => {
            if (id) setAnswers((a) => ({ ...a, [turn.id]: id }));
            setBusy(false);
          }}
        />
      ))}
      <form className={styles.askForm} onSubmit={submit}>
        <input
          type="text"
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          placeholder="Ask anything about this figure"
          aria-label="Ask about this figure"
          maxLength={2000}
        />
        {/* The same height as the box beside it, and quiet until there's something to send. */}
        <Button type="submit" disabled={busy || !draft.trim()}>
          Ask
        </Button>
      </form>
    </section>
  );
}

function Answer({
  figure,
  date,
  turn,
  onPreview,
  onDone,
}: {
  figure: string;
  date?: string;
  turn: Turn;
  onPreview: (change: SettingChange) => void;
  onDone: (outputId: string | undefined) => void;
}) {
  const { run, start } = useCoachRun();
  const done = useRef(onDone);
  useEffect(() => {
    done.current = onDone;
  }, [onDone]);
  useEffect(() => {
    void start((signal) =>
      coachStream('/api/v1/stats/working/questions', {
        body: { figure, date, question: turn.question, followUpOf: turn.followUpOf },
        signal,
      }),
    );
  }, [figure, date, turn, start]);
  const finished = !run.running && (run.output != null || run.failure != null || run.problem != null);
  const outputId = run.output?.id;
  useEffect(() => {
    if (finished) done.current(outputId);
  }, [finished, outputId]);
  const button = (marker: PreviewMarker) => (
    <Button
      className={styles.previewChip}
      onClick={() =>
        onPreview({
          key: marker.key,
          name: marker.name,
          value: marker.value,
          current: marker.current,
          fromCoach: true,
        })
      }
    >
      Preview: {marker.name} {settingValueText(marker.key, marker.value)}
    </Button>
  );
  return (
    <article className={styles.turn}>
      <p className={styles.question}>{turn.question}</p>
      {run.output ? (
        <CoachMarkdown source={run.output.bodyMd ?? ''} preview={button} />
      ) : (
        <RunView run={run} />
      )}
    </article>
  );
}
