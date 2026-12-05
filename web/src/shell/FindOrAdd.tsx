import { useEffect, useEffectEvent, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { ArrowRight, NotebookPen, Sparkles } from 'lucide-react';
import { useAskCoach } from '../features/coach/conversation';
import { LogItem } from '../features/log/LogConversation';
import { useSharedLogChat } from '../features/log/sharedChat';
import { waitingFrom } from '../features/log/useLogChat';
import { CoachMarkdown } from '../features/coach/CoachMarkdown';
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
  { kind: 'Screen', label: 'Log', path: '/log' },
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
 * Find or add (FR-WEB-15, D77): one box over any page that both finds and adds. A goal's, chart's,
 * category's or screen's name lists it to jump to. Anything else is logged from the box, in the
 * Log page's conversation, with what came of it shown here with Undo while the page stays put; a
 * question opens Ask your coach with it asked. Carry on in Log opens the conversation. Opened by ⌘K.
 */
export function FindOrAdd() {
  const panel = usePanel();
  const navigate = useNavigate();
  const askCoach = useAskCoach();
  const chat = useSharedLogChat();
  const [text, setText] = useState(panel.findText);
  // What's been logged from the box: the chat from after this key on, and text waiting for the chat to open.
  const [loggedFrom, setLoggedFrom] = useState<number | null>(null);
  const [queued, setQueued] = useState<string | null>(null);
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
  // Something in a reply that goes elsewhere (Ask your coach, Review it) closes the box behind it.
  const { pathname } = useLocation();
  const openedOn = useRef(pathname);
  const { setFinding } = panel;
  useEffect(() => {
    if (pathname !== openedOn.current) setFinding(false);
  }, [pathname, setFinding]);
  const carryOn = () => {
    close();
    void navigate('/log');
  };
  const log = (what: string) => {
    if (!chat || chat.state !== 'ready' || !chat.canSend) {
      setQueued(what);
      return;
    }
    setLoggedFrom(Math.max(-1, ...chat.items.map((item) => item.key)));
    void chat.send(what);
  };
  // Text logged before today's conversation had opened goes as soon as it has.
  const ready = chat?.state === 'ready' && chat.canSend;
  const logQueued = useEffectEvent((what: string) => log(what));
  useEffect(() => {
    if (!queued || !ready) return;
    // The queue is let go as its text is sent, which is what the effect is for.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setQueued(null);
    logQueued(queued);
  }, [queued, ready]);

  const choose = (choice: Choice | undefined) => {
    if (!choice) {
      // Enter with nothing typed after logging carries on in Log.
      if (loggedFrom !== null && !text.trim()) carryOn();
      return;
    }
    if (choice.type === 'log') {
      log(choice.text);
      setText('');
      setActive(0);
      return;
    }
    close();
    if (choice.type === 'go') void navigate(choice.to.path);
    else askCoach(choice.text);
  };

  const since = loggedFrom === null || !chat ? [] : chat.items.filter((item) => item.key > loggedFrom);
  const waiting = waitingFrom(since);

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
      {(queued || loggedFrom !== null) && (
        <section className={styles.result} aria-label="Logged from here" aria-live="polite">
          {queued && <p className="muted">Opening today’s log…</p>}
          {chat && since.slice(0, waiting).map((item) => <LogItem key={item.key} item={item} chat={chat} />)}
          {chat?.reply && (
            <div className={styles.reply}>
              {chat.reply.text ? (
                <CoachMarkdown source={chat.reply.text} />
              ) : (
                <p className="muted">Working on it…</p>
              )}
            </div>
          )}
          {chat && since.slice(waiting).map((item) => <LogItem key={item.key} item={item} chat={chat} />)}
          <button type="button" className={styles.carryOn} onClick={carryOn}>
            <NotebookPen aria-hidden />
            Carry on in Log
          </button>
        </section>
      )}
    </dialog>
  );
}
