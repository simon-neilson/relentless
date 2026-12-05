import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { useNavigate } from 'react-router';
import { ArrowRight, NotebookPen, Sparkles } from 'lucide-react';
import { isoDate, today } from '../lib/dates';
import { useGoals } from '../features/today/data';
import { categoryPath, useSessionMenu } from '../features/train/sessionMenu';
import { catalog } from '../features/trends/catalog';
import { useMeasurementTypes } from '../features/trends/data';
import { useSettingsIndex } from '../features/settings/SettingsSearch';
import { searchEntries } from '../features/settings/settingsIndex';
import { AREAS } from './areas';
import { choicesFor, type Choice, type Destination } from './findOrAdd';
import { usePanel } from './panel';
import styles from './FindOrAdd.module.css';

const SCREENS: Destination[] = [
  { kind: 'Screen', label: 'Today', path: '/' },
  { kind: 'Screen', label: 'Goals', path: '/goals' },
  { kind: 'Screen', label: 'Everything else', path: '/trends' },
  { kind: 'Screen', label: 'Coach', path: '/coach' },
  { kind: 'Screen', label: 'Your week', path: '/your-week' },
  ...AREAS.filter((a) => a.personal).map((a): Destination => ({
    kind: 'Screen',
    label: a.label,
    path: a.path,
  })),
];

/**
 * Find or add (FR-WEB-15): one box that both finds and adds. A goal's, chart's, category's or
 * screen's name lists it to jump to; anything else goes to the Log as something to log, or to Coach
 * when it reads as a question. Opened by ⌘K in the Goals layout.
 */
export function FindOrAdd() {
  const panel = usePanel();
  const navigate = useNavigate();
  const [text, setText] = useState('');
  const [active, setActive] = useState(0);
  const dialog = useRef<HTMLDialogElement>(null);
  const id = useId();

  const goals = useGoals(isoDate(today())).data?.goals;
  const categories = useSessionMenu().data?.categories;
  const types = useMeasurementTypes().data?.types;
  const all = useMemo<Destination[]>(
    () => [
      ...(goals ?? []).map((g): Destination => ({
        kind: 'Goal',
        label: g.name ?? '',
        path: `/goals/${g.id}`,
      })),
      ...(categories ?? []).map((c): Destination => ({
        kind: 'Category',
        label: c.name ?? '',
        path: categoryPath(c.key),
      })),
      ...catalog(types ?? []).map((m): Destination => ({
        kind: 'Chart',
        label: m.label,
        path: `/trends?metrics=${encodeURIComponent(m.metric)}`,
      })),
      ...SCREENS,
    ],
    [goals, categories, types],
  );
  // Settings, matched as Search settings matches them, under their own heading (FR-SET-08).
  const settingsIndex = useSettingsIndex();
  const settings = searchEntries(settingsIndex, text, 4)
    .filter((hit) => hit.entry.path)
    .map((hit): Destination => ({ kind: 'Setting', label: hit.entry.name, path: hit.entry.path! }));
  const choices = choicesFor(text, all, 6, settings);
  const firstSetting = choices.findIndex((c) => c.type === 'go' && c.to.kind === 'Setting');

  useEffect(() => {
    const element = dialog.current;
    if (element && !element.open) element.showModal?.();
    return () => element?.close?.();
  }, []);

  const close = () => panel.setFinding(false);
  const choose = (choice: Choice | undefined) => {
    if (!choice) return;
    close();
    if (choice.type === 'go') void navigate(choice.to.path);
    else if (choice.type === 'ask') panel.askCoach(choice.text);
    else panel.ask(choice.text);
  };

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const step = event.key === 'ArrowDown' ? 1 : -1;
      setActive((i) => (choices.length ? (i + step + choices.length) % choices.length : 0));
    } else if (event.key === 'Enter') {
      event.preventDefault();
      choose(choices[active]);
    }
  }

  return (
    <dialog
      ref={dialog}
      className={styles.dialog}
      aria-label="Find or add"
      onCancel={(event) => {
        event.preventDefault();
        close();
      }}
      onClick={(event) => {
        if (event.target === dialog.current) close();
      }}
    >
      <input
        className={styles.input}
        autoFocus
        role="combobox"
        aria-expanded={choices.length > 0}
        aria-controls={`${id}-list`}
        aria-activedescendant={choices.length ? `${id}-${active}` : undefined}
        placeholder="Find a goal, chart, screen or setting, or type something to log or ask"
        value={text}
        onChange={(event) => {
          setText(event.target.value);
          setActive(0);
        }}
        onKeyDown={onKeyDown}
      />
      {choices.length > 0 && (
        <ul id={`${id}-list`} role="listbox" className={styles.list}>
          {choices.map((choice, index) => [
            index === firstSetting && (
              <li key="settings-heading" role="presentation" className={`label ${styles.heading}`}>
                Settings
              </li>
            ),
            <li
              key={choice.type === 'go' ? choice.to.path : choice.type}
              id={`${id}-${index}`}
              role="option"
              aria-selected={index === active}
              className={styles.option}
              onMouseEnter={() => setActive(index)}
              onClick={() => choose(choice)}
            >
              {choice.type === 'go' ? (
                <>
                  <ArrowRight aria-hidden />
                  <span className={styles.label}>{choice.to.label}</span>
                  <span className="muted">{choice.to.kind}</span>
                </>
              ) : choice.type === 'log' ? (
                <>
                  <NotebookPen aria-hidden />
                  <span className={styles.label}>Log “{choice.text}”</span>
                </>
              ) : (
                <>
                  <Sparkles aria-hidden />
                  <span className={styles.label}>Ask the coach “{choice.text}”</span>
                </>
              )}
            </li>,
          ])}
        </ul>
      )}
    </dialog>
  );
}
