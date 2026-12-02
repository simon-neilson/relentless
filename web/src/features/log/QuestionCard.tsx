import { useId, useState, type FormEvent, type ReactNode } from 'react';
import { CircleHelp } from 'lucide-react';
import { Button } from '../../ui/Button';
import { numberProblem, previewLines, shownAnswer } from './chat';
import type { AgentQuestion, Answer } from './data';
import styles from './Log.module.css';

/**
 * A question from the coach with the control it asks for, or a change to confirm (FR-NLI-06).
 * Once answered, it shows the answer instead.
 */
export function QuestionCard({
  question,
  answered,
  disabled,
  onAnswer,
}: {
  question: AgentQuestion;
  answered?: string;
  disabled?: boolean;
  onAnswer: (answer: Answer, shown: string) => void;
}) {
  const confirm = question.type === 'confirm';
  const value = (v: unknown) => onAnswer({ value: v }, shownAnswer(question, v));
  return (
    <section
      className={styles.question}
      aria-label={confirm ? 'Confirm a change' : 'A question from your coach'}
    >
      <p className={styles.prompt}>
        {!confirm && <CircleHelp aria-hidden />}
        {question.prompt}
      </p>
      {question.why && <p className="muted caption">{question.why}</p>}
      {confirm && <Preview lines={previewLines(question.preview)} />}
      {answered ? (
        <p className={styles.answer}>{answered}</p>
      ) : (
        <>
          {confirm ? (
            <div className={styles.choices}>
              <Button disabled={disabled} onClick={() => onAnswer({ confirmed: false }, 'Cancelled')}>
                Cancel
              </Button>
              <Button
                variant="primary"
                disabled={disabled}
                onClick={() => onAnswer({ confirmed: true }, 'Confirmed')}
              >
                Confirm
              </Button>
            </div>
          ) : (
            <Controls question={question} disabled={disabled} onValue={value} />
          )}
          {question.allowSkip && !confirm && (
            <button
              type="button"
              className={styles.skip}
              disabled={disabled}
              onClick={() => onAnswer({ skipped: true }, 'Skipped')}
            >
              Skip
            </button>
          )}
        </>
      )}
    </section>
  );
}

function Preview({ lines }: { lines: string[] }) {
  if (!lines.length) return null;
  return (
    <div className={styles.preview}>
      {lines.slice(0, 30).map((line, index) => (
        <p key={index}>{line}</p>
      ))}
      {lines.length > 30 && <p>and {lines.length - 30} more</p>}
    </div>
  );
}

function Controls({
  question,
  disabled,
  onValue,
}: {
  question: AgentQuestion;
  disabled?: boolean;
  onValue: (value: unknown) => void;
}) {
  const options = question.options ?? [];
  switch (question.type) {
    case 'single_choice':
      return (
        <div className={styles.choices}>
          {options.map((option) => (
            <Button key={option.value} disabled={disabled} onClick={() => onValue(option.value)}>
              {option.label}
            </Button>
          ))}
        </div>
      );
    case 'multiple_choice':
      return <MultipleChoice question={question} disabled={disabled} onValue={onValue} />;
    case 'yes_no':
      return (
        <div className={styles.choices}>
          <Button disabled={disabled} onClick={() => onValue(true)}>
            Yes
          </Button>
          <Button disabled={disabled} onClick={() => onValue(false)}>
            No
          </Button>
        </div>
      );
    case 'number':
      return <NumberAnswer question={question} disabled={disabled} onValue={onValue} />;
    case 'range':
      return <NumberAnswer question={question} disabled={disabled} onValue={onValue} range />;
    case 'date':
    case 'date_range':
      return <DateAnswer range={question.type === 'date_range'} disabled={disabled} onValue={onValue} />;
    case 'long_text':
      return <TextAnswer long disabled={disabled} onValue={onValue} />;
    default:
      return <TextAnswer disabled={disabled} onValue={onValue} />;
  }
}

function Form({
  onSubmit,
  disabled,
  problem,
  children,
}: {
  onSubmit: () => void;
  disabled?: boolean;
  problem?: string | null;
  children: ReactNode;
}) {
  return (
    <form
      className={styles.answerForm}
      onSubmit={(event: FormEvent) => {
        event.preventDefault();
        onSubmit();
      }}
    >
      <div className={styles.fields}>
        {children}
        <Button type="submit" variant="primary" disabled={disabled}>
          Answer
        </Button>
      </div>
      {problem && (
        <p className={styles.problem} role="alert">
          {problem}
        </p>
      )}
    </form>
  );
}

function MultipleChoice({
  question,
  disabled,
  onValue,
}: {
  question: AgentQuestion;
  disabled?: boolean;
  onValue: (value: unknown) => void;
}) {
  const [chosen, setChosen] = useState<string[]>([]);
  const options = question.options ?? [];
  return (
    <Form
      disabled={disabled || chosen.length === 0}
      onSubmit={() => onValue(options.map((o) => o.value!).filter((v) => chosen.includes(v)))}
    >
      <div className={styles.checks}>
        {options.map((option) => (
          <label key={option.value} className={styles.check}>
            <input
              type="checkbox"
              checked={chosen.includes(option.value!)}
              onChange={(event) =>
                setChosen((all) =>
                  event.target.checked ? [...all, option.value!] : all.filter((v) => v !== option.value),
                )
              }
            />
            {option.label}
          </label>
        ))}
      </div>
    </Form>
  );
}

function NumberAnswer({
  question,
  disabled,
  range,
  onValue,
}: {
  question: AgentQuestion;
  disabled?: boolean;
  range?: boolean;
  onValue: (value: unknown) => void;
}) {
  const id = useId();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const read = (text: string) => (text.trim() === '' ? null : Number(text));
  const submit = () => {
    const a = read(from);
    const b = read(to);
    const wrong = numberProblem(question, a) ?? (range ? numberProblem(question, b) : null);
    if (wrong) return setProblem(wrong);
    if (range && b! < a!) return setProblem('The second number can’t be less than the first.');
    setProblem(null);
    onValue(range ? { from: a, to: b } : a);
  };
  const field = (value: string, set: (v: string) => void, label: string) => (
    <label className={styles.numberField}>
      <span className="visually-hidden">{label}</span>
      <input
        type="number"
        inputMode="decimal"
        step="any"
        min={question.min ?? undefined}
        max={question.max ?? undefined}
        value={value}
        aria-describedby={question.unit ? `${id}-unit` : undefined}
        onChange={(event) => set(event.target.value)}
      />
    </label>
  );
  return (
    <Form onSubmit={submit} disabled={disabled} problem={problem}>
      {field(from, setFrom, range ? 'From' : 'Number')}
      {range && <span aria-hidden>–</span>}
      {range && field(to, setTo, 'To')}
      {question.unit && (
        <span id={`${id}-unit`} className="muted">
          {question.unit}
        </span>
      )}
    </Form>
  );
}

function DateAnswer({
  range,
  disabled,
  onValue,
}: {
  range?: boolean;
  disabled?: boolean;
  onValue: (value: unknown) => void;
}) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const submit = () => {
    if (!from || (range && !to)) return setProblem(range ? 'Choose both dates.' : 'Choose a date.');
    if (range && to < from) return setProblem('The end can’t be before the start.');
    setProblem(null);
    onValue(range ? { from, to } : from);
  };
  return (
    <Form onSubmit={submit} disabled={disabled} problem={problem}>
      <label className={styles.dateField}>
        <span className="visually-hidden">{range ? 'From' : 'Date'}</span>
        <input type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
      </label>
      {range && (
        <label className={styles.dateField}>
          <span className="visually-hidden">To</span>
          <input
            type="date"
            value={to}
            min={from || undefined}
            onChange={(event) => setTo(event.target.value)}
          />
        </label>
      )}
    </Form>
  );
}

function TextAnswer({
  long,
  disabled,
  onValue,
}: {
  long?: boolean;
  disabled?: boolean;
  onValue: (value: unknown) => void;
}) {
  const [text, setText] = useState('');
  const submit = () => {
    if (text.trim()) onValue(text.trim());
  };
  return (
    <Form onSubmit={submit} disabled={disabled || !text.trim()}>
      <label className={styles.textField}>
        <span className="visually-hidden">Your answer</span>
        {long ? (
          <textarea
            rows={3}
            value={text}
            maxLength={2000}
            onChange={(event) => setText(event.target.value)}
          />
        ) : (
          <input type="text" value={text} maxLength={200} onChange={(event) => setText(event.target.value)} />
        )}
      </label>
    </Form>
  );
}
