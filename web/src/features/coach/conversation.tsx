import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { ArrowUp } from 'lucide-react';
import { Output, RunView } from './CoachViews';
import { coachKeys } from './data';
import { CoachProblem, coachStream } from './stream';
import { step, type CoachRun } from './useCoachRun';
import styles from './CoachViews.module.css';

/** A question asked in Ask your coach, and its answer as it's written. */
export interface Turn {
  id: number;
  question: string;
  run: CoachRun;
}

interface Conversation {
  turns: Turn[];
  /** Asks [question], carrying on from the last answer. */
  ask: (question: string) => void;
}

const ConversationContext = createContext<Conversation | null>(null);

/**
 * Ask your coach's conversation (FR-COACH-05, D77), held by the shell for the visit, so an answer
 * keeps being written when you leave Coach and is there when you come back. Each answer is also
 * kept on the server under Your questions. Memory only (FR-WEB-11).
 */
export function CoachConversationProvider({ children }: { children: ReactNode }) {
  const client = useQueryClient();
  const [turns, setTurns] = useState<Turn[]>([]);
  const lastAnswer = useRef<string | null>(null);
  const nextId = useRef(1);
  const running = useRef(new Set<AbortController>());

  useEffect(() => {
    const all = running.current;
    return () => all.forEach((controller) => controller.abort());
  }, []);

  const ask = useCallback(
    (question: string) => {
      const text = question.trim();
      if (!text) return;
      const id = nextId.current++;
      const followUpOf = lastAnswer.current;
      let run: CoachRun = { text: '', running: true };
      const update = (next: CoachRun) => {
        run = next;
        setTurns((all) => all.map((turn) => (turn.id === id ? { ...turn, run: next } : turn)));
      };
      setTurns((all) => [...all, { id, question: text, run }]);
      const controller = new AbortController();
      running.current.add(controller);
      void (async () => {
        try {
          const events = coachStream('/api/v1/coach/questions', {
            body: { question: text, followUpOf },
            signal: controller.signal,
          });
          for await (const event of events) {
            if (controller.signal.aborted) return;
            update(step(run, event));
            if (event.type === 'done') {
              if (event.output.id) lastAnswer.current = event.output.id;
              void client.invalidateQueries({ queryKey: coachKeys.questions });
            }
          }
          if (run.running && !controller.signal.aborted) {
            update({ ...run, running: false, failure: { code: 'FAILED', message: '' } });
          }
        } catch (error) {
          if (controller.signal.aborted) return;
          const problem = error instanceof CoachProblem ? error : new CoachProblem('OFFLINE', 0);
          update({ ...run, running: false, problem });
        } finally {
          running.current.delete(controller);
        }
      })();
    },
    [client],
  );

  const value = useMemo(() => ({ turns, ask }), [turns, ask]);
  return <ConversationContext.Provider value={value}>{children}</ConversationContext.Provider>;
}

function useConversation(): Conversation {
  const value = useContext(ConversationContext);
  if (!value) throw new Error('useConversation outside CoachConversationProvider');
  return value;
}

/** Opens Coach's Ask your coach with [question] asked (FR-NLI-10, FR-WEB-15). */
export function useAskCoach(): (question: string) => void {
  const { ask } = useConversation();
  const navigate = useNavigate();
  return useCallback(
    (question: string) => {
      ask(question);
      void navigate('/coach/ask');
    },
    [ask, navigate],
  );
}

/** Ask your coach: the questions and answers of this visit, with the input under them. */
export function AskConversation() {
  const { turns, ask } = useConversation();
  const [draft, setDraft] = useState('');
  const input = useRef<HTMLTextAreaElement>(null);
  const end = useRef<HTMLDivElement>(null);
  const count = turns.length;
  const writing = turns.at(-1)?.run.text.length ?? 0;

  useEffect(() => {
    input.current?.focus();
  }, []);
  useEffect(() => {
    end.current?.scrollIntoView?.({ block: 'end' });
  }, [count, writing]);

  function submit(event?: FormEvent) {
    event?.preventDefault();
    if (!draft.trim()) return;
    ask(draft);
    setDraft('');
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  return (
    <div className={styles.conversation}>
      <section className={styles.section} aria-label="Questions and answers" aria-live="polite">
        {turns.length === 0 && (
          <p className="muted">Ask about your progress, food or training. Answers come from your own data.</p>
        )}
        {turns.map((turn) => (
          <article key={turn.id} className={styles.turn}>
            <p className={styles.question}>{turn.question}</p>
            {turn.run.output ? <Output output={turn.run.output} /> : <RunView run={turn.run} />}
          </article>
        ))}
        <div ref={end} />
      </section>
      <form className={styles.ask} onSubmit={submit}>
        <label htmlFor="coach-ask" className="visually-hidden">
          Ask your coach
        </label>
        <textarea
          id="coach-ask"
          ref={input}
          rows={1}
          value={draft}
          maxLength={2000}
          placeholder="Ask about your progress, food or training…"
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={onKeyDown}
        />
        <button type="submit" className={styles.send} aria-label="Send" disabled={!draft.trim()}>
          <ArrowUp aria-hidden />
        </button>
      </form>
    </div>
  );
}
