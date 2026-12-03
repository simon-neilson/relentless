import { useState, type FormEvent } from 'react';
import { CalendarDays } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { StatusChip } from '../../ui/StatusChip';
import {
  calendarProblem,
  feedStatus,
  useAddCalendarFeed,
  useCalendarFeeds,
  useReadCalendarFeed,
  useRemoveCalendarFeed,
  words,
  type CalendarFeed,
} from './calendarFeeds';
import styles from './Settings.module.css';

/**
 * Calendar feeds (SPEC FR-SRC-08): calendars you subscribe to by their iCal link, whose dates show
 * as Coming up. What's read and why comes first (FR-SRC-02). Nothing on a calendar becomes a
 * session (FR-TRN-45).
 */
export function CalendarFeedsCard() {
  const feeds = useCalendarFeeds();
  const [adding, setAdding] = useState(false);
  const list = feeds.data?.feeds ?? [];
  const room = list.length < (feeds.data?.maxFeeds ?? 10);

  return (
    <GlassCard className={styles.card} aria-labelledby="calendar-feeds-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="calendar-feeds-title" className={styles.cardTitle}>
            Calendar feeds
          </h2>
          <p className="muted">
            Paste a calendar’s iCal link, such as your school’s, and its tests, due dates and events show on
            Today as Coming up, so your coach can plan around them. It reads each item’s title, day and time
            for the next 60 days, when you add it and when you open Relentless after 6 hours.
          </p>
          <p className="caption muted">
            Nothing on a calendar becomes a session: a class on a timetable or a due date isn’t a record that
            anything was done. Treat the link like a password. A parent’s link brings every child’s calendar,
            so a student should connect their own.
          </p>
        </div>
      </header>
      {list.length > 0 && (
        <ul className={styles.rows}>
          {list.map((feed) => (
            <FeedRow key={feed.id} feed={feed} />
          ))}
        </ul>
      )}
      {adding ? (
        <AddFeed onDone={() => setAdding(false)} />
      ) : (
        room && (
          <div className={styles.formActions}>
            <Button onClick={() => setAdding(true)}>Add a calendar</Button>
          </div>
        )
      )}
    </GlassCard>
  );
}

function FeedRow({ feed }: { feed: CalendarFeed }) {
  const read = useReadCalendarFeed();
  const remove = useRemoveCalendarFeed();
  const [confirming, setConfirming] = useState(false);
  return (
    <li className={styles.row}>
      <CalendarDays className={styles.deviceIcon} aria-hidden />
      <div className={styles.rowText}>
        <span className={styles.rowLabel}>{feed.name}</span>
        <span className="caption muted">{feedStatus(feed)}</span>
        {(read.isError || remove.isError) && (
          <span className={styles.problem}>{calendarProblem(read.error ?? remove.error)}</span>
        )}
      </div>
      {feed.status === 'FAILING' && <StatusChip tone="warn">Needs attention</StatusChip>}
      {confirming ? (
        <div className={styles.formActions} role="group" aria-label={`Remove ${feed.name}`}>
          <Button variant="ghost" onClick={() => setConfirming(false)}>
            Keep
          </Button>
          <Button disabled={remove.isPending} onClick={() => remove.mutate(feed.id!)}>
            Remove it and its dates
          </Button>
        </div>
      ) : (
        <div className={styles.formActions}>
          <Button variant="ghost" disabled={read.isPending} onClick={() => read.mutate(feed.id!)}>
            Read now
          </Button>
          <Button variant="ghost" onClick={() => setConfirming(true)} aria-label={`Remove ${feed.name}`}>
            Remove
          </Button>
        </div>
      )}
    </li>
  );
}

function AddFeed({ onDone }: { onDone: () => void }) {
  const add = useAddCalendarFeed();
  const [name, setName] = useState('');
  const [link, setLink] = useState('');
  const [leaveOutRepeats, setLeaveOutRepeats] = useState(true);
  const [only, setOnly] = useState('');
  const [leaveOut, setLeaveOut] = useState('');
  const ready = name.trim() !== '' && link.trim() !== '' && !add.isPending;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    add.mutate(
      {
        name: name.trim(),
        link: link.trim(),
        leaveOutRepeats,
        onlyWords: words(only),
        leaveOutWords: words(leaveOut),
      },
      { onSuccess: onDone },
    );
  };

  return (
    <form className={styles.form} onSubmit={submit} aria-label="Add a calendar">
      <label className={styles.field}>
        <span className="label">Calendar link</span>
        <input
          className={styles.input}
          value={link}
          onChange={(e) => setLink(e.target.value)}
          placeholder="webcal:// or https://"
          autoComplete="off"
          spellCheck={false}
        />
        <span className="caption muted">
          Copy the iCal or calendar subscription link from the app or site that has your calendar.
        </span>
      </label>
      <label className={styles.field}>
        <span className="label">Name</span>
        <input
          className={styles.input}
          value={name}
          maxLength={60}
          onChange={(e) => setName(e.target.value)}
          placeholder="For example, School"
        />
      </label>
      <label className={styles.field}>
        <span>
          <input
            type="checkbox"
            checked={leaveOutRepeats}
            onChange={(e) => setLeaveOutRepeats(e.target.checked)}
          />{' '}
          Leave out what repeats, such as a timetable’s classes
        </span>
      </label>
      <label className={styles.field}>
        <span className="label">Only items with these words</span>
        <input
          className={styles.input}
          value={only}
          onChange={(e) => setOnly(e.target.value)}
          placeholder="Optional, separated by commas, such as test, due"
        />
      </label>
      <label className={styles.field}>
        <span className="label">Leave out items with these words</span>
        <input
          className={styles.input}
          value={leaveOut}
          onChange={(e) => setLeaveOut(e.target.value)}
          placeholder="Optional, separated by commas"
        />
      </label>
      <div className={styles.formActions}>
        {add.isError && <span className={styles.problem}>{calendarProblem(add.error)}</span>}
        <Button variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={!ready}>
          {add.isPending ? 'Reading…' : 'Read and add'}
        </Button>
      </div>
    </form>
  );
}
