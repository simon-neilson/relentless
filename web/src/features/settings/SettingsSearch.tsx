import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { useNavigate } from 'react-router';
import { Search } from 'lucide-react';
import { useIsDemo } from '../../auth/demo';
import { isTyping } from '../../shell/useShortcuts';
import { SomethingOffDialog } from '../../shell/SomethingOff';
import { useSharing } from '../sharing/data';
import { useCalendarFeeds } from './calendarFeeds';
import { useSettings } from './data';
import {
  buildIndex,
  searchEntries,
  settingsPath,
  type SettingsEntry,
  type SettingsHit,
} from './settingsIndex';
import { formatValue } from './SettingsPage';
import styles from './Settings.module.css';

/**
 * Everything Search settings finds for this person (FR-SET-08): the categories, the web's places,
 * the server's settings, and your calendar feeds and the people you share with, by name.
 */
export function useSettingsIndex(): SettingsEntry[] {
  const demo = useIsDemo();
  const settings = useSettings().data?.settings;
  const feeds = useCalendarFeeds().data?.feeds;
  const shares = useSharing().data?.shares;
  return useMemo(
    () =>
      buildIndex({
        settings: settings ?? [],
        demo,
        valueOf: (s) => formatValue(s, s.value),
        own: demo
          ? []
          : [
              ...(feeds ?? []).map((f) => ({
                id: `own.feed.${f.id}`,
                name: f.name ?? '',
                place: 'Apps & devices › Calendar feed',
                path: settingsPath('devices', 'calendarFeeds'),
              })),
              ...(shares ?? []).map((share) => ({
                id: `own.person.${share.id}`,
                name: share.manager?.displayName ?? '',
                place: 'Privacy & security › Shares with you',
                path: settingsPath('privacy', 'sharing'),
              })),
            ].filter((t) => t.name),
      }),
    [settings, demo, feeds, shares],
  );
}

/**
 * Search settings, above the categories (FR-SET-08). `/` reaches it from anywhere on the page. A
 * result opens its category at the control; an answer shows in place; nothing found offers Tell
 * us, which opens Something's off with the words filled in. What's typed stays in the browser.
 */
export function SettingsSearch() {
  const navigate = useNavigate();
  const index = useSettingsIndex();
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const [answer, setAnswer] = useState<SettingsEntry | null>(null);
  const [telling, setTelling] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const id = useId();
  const hits = searchEntries(index, query);

  useEffect(() => {
    function onKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key !== '/' || event.metaKey || event.ctrlKey || event.altKey) return;
      if (isTyping(event.target)) return;
      event.preventDefault();
      input.current?.focus();
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const open = (hit: SettingsHit | undefined) => {
    if (!hit) return;
    if (hit.entry.answer) setAnswer(hit.entry);
    else if (hit.entry.path) void navigate(hit.entry.path, { replace: true });
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const step = event.key === 'ArrowDown' ? 1 : -1;
      setActive((i) => (hits.length ? (i + step + hits.length) % hits.length : 0));
    } else if (event.key === 'Enter') {
      event.preventDefault();
      open(hits[active]);
    } else if (event.key === 'Escape') {
      setQuery('');
      setAnswer(null);
    }
  };

  return (
    <div className={styles.searchBox}>
      <label className={styles.search}>
        <Search aria-hidden />
        <input
          ref={input}
          type="search"
          role="combobox"
          aria-label="Search settings"
          aria-expanded={hits.length > 0}
          aria-controls={`${id}-results`}
          aria-activedescendant={hits.length ? `${id}-${active}` : undefined}
          placeholder="Search settings ( / )"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            setActive(0);
            setAnswer(null);
          }}
          onKeyDown={onKeyDown}
        />
      </label>
      {answer && (
        <p className={styles.answer} role="status">
          <strong>{answer.name}.</strong> {answer.answer}
        </p>
      )}
      {query.trim() && hits.length === 0 && (
        <div className={styles.nothing}>
          <p className="muted">Nothing in settings matches “{query.trim()}”.</p>
          <button type="button" className={styles.link} onClick={() => setTelling(true)}>
            Tell us what you looked for
          </button>
        </div>
      )}
      {hits.length > 0 && (
        <ul id={`${id}-results`} role="listbox" aria-label="Settings found" className={styles.results}>
          {hits.map((hit, i) => (
            <li
              key={hit.entry.id}
              id={`${id}-${i}`}
              role="option"
              aria-selected={i === active}
              className={styles.result}
              onMouseEnter={() => setActive(i)}
              onClick={() => open(hit)}
            >
              <span className={styles.resultName}>{hit.entry.name}</span>
              <span className="caption muted">
                {[hit.entry.place, hit.alsoWord && `Also called “${hit.alsoWord}”`]
                  .filter(Boolean)
                  .join(' · ')}
              </span>
              {hit.entry.value && <span className={`caption ${styles.resultValue}`}>{hit.entry.value}</span>}
            </li>
          ))}
        </ul>
      )}
      {telling && (
        <SomethingOffDialog
          initialWords={`Looked for in settings: ${query.trim()}`}
          onClose={() => setTelling(false)}
        />
      )}
    </div>
  );
}
