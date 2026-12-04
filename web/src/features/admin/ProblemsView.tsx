import { Fragment, useEffect, useState } from 'react';
import { authFetch } from '../../api/client';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { CLIENTS, CardHead, Loading, dayText } from './AdminViews';
import {
  minutesText,
  share,
  tableText,
  useFirstRun,
  useProblems,
  type FirstRunRow,
  type Note,
  type Period,
  type Problem,
} from './data';
import styles from './Admin.module.css';

const KINDS: Record<string, string> = {
  crash: 'Crash',
  request: 'Request failed',
  shown: 'Error shown',
  log_failed: 'Log failed',
  log_retry: 'Log retried',
  stuck: 'Stuck',
  server: 'Server error',
};

const timeOfDay = new Intl.DateTimeFormat('en-AU', {
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
});

function atText(iso: string | null | undefined): string {
  return iso ? timeOfDay.format(new Date(iso)) : '–';
}

function kindText(kind: string | null | undefined): string {
  return kind ? (KINDS[kind] ?? kind) : '–';
}

function clientText(client: string | null | undefined): string {
  if (!client) return '–';
  return client === 'server' ? 'Server' : (CLIENTS[client] ?? client);
}

type KindFilter = 'all' | 'crash' | 'requests' | 'logs' | 'shown';

const FILTERS: { value: KindFilter; label: string }[] = [
  { value: 'all', label: 'All' },
  { value: 'crash', label: 'Crashes' },
  { value: 'requests', label: 'Requests' },
  { value: 'logs', label: 'Logging' },
  { value: 'shown', label: 'Shown' },
];

function matches(filter: KindFilter, kind: string | null | undefined): boolean {
  switch (filter) {
    case 'all':
      return true;
    case 'crash':
      return kind === 'crash';
    case 'requests':
      return kind === 'request' || kind === 'server';
    case 'logs':
      return kind === 'log_failed' || kind === 'log_retry' || kind === 'stuck';
    case 'shown':
      return kind === 'shown';
  }
}

/**
 * The screenshot sent with a note (FR-ADM-16). It may show health data, so it's fetched only when
 * asked for, held as a blob URL in memory while it shows, and never cached.
 */
function NoteScreenshot({ screenshotRef }: { screenshotRef: string }) {
  const [shown, setShown] = useState(false);
  const [large, setLarge] = useState(false);
  const [url, setUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!shown) return;
    let live = true;
    let made: string | null = null;
    void (async () => {
      try {
        const response = await authFetch(
          new Request(`/api/v1/admin/problems/screenshots/${encodeURIComponent(screenshotRef)}`, {
            cache: 'no-store',
          }),
        );
        if (!response.ok) throw new Error(String(response.status));
        const blob = await response.blob();
        if (!live) return;
        made = URL.createObjectURL(blob);
        setUrl(made);
      } catch {
        if (live) setFailed(true);
      }
    })();
    return () => {
      live = false;
      if (made) URL.revokeObjectURL(made);
      setUrl(null);
    };
  }, [shown, screenshotRef]);

  if (!shown) {
    return (
      <Button variant="ghost" onClick={() => setShown(true)}>
        Show the screenshot
      </Button>
    );
  }
  if (failed)
    return <p className={styles.muted}>The screenshot couldn’t be opened. It may have been deleted.</p>;
  if (!url) return <p className={styles.muted}>Opening the screenshot…</p>;
  return (
    <div className={styles.noteShot}>
      <button
        type="button"
        className={large ? styles.noteShotLarge : undefined}
        onClick={() => setLarge((l) => !l)}
        aria-label={large ? 'Make the screenshot smaller' : 'Make the screenshot larger'}
      >
        <img src={url} alt="The screen they were on when they sent it" />
      </button>
      <Button variant="ghost" onClick={() => setShown(false)}>
        Hide it
      </Button>
    </div>
  );
}

// ---- Problems and Something's off notes (FR-ADM-15, FR-ADM-16) ----

export function ProblemsView({ period }: { period: Period }) {
  const problems = useProblems(period);
  const [filter, setFilter] = useState<KindFilter>('all');
  const [open, setOpen] = useState<string | null>(null);
  const p = problems.data;
  if (!p) return <Loading error={problems.error} />;
  const notes: Note[] = p.notes ?? [];
  const rows: Problem[] = (p.problems ?? []).filter((r) => matches(filter, r.kind));
  const total = rows.reduce((sum, r) => sum + (r.count ?? 0), 0);
  const header = [
    'Day',
    'Person',
    'Kind',
    'Client',
    'Build',
    'Screen',
    'Detail',
    'Times',
    'First',
    'Last',
    'Stack',
  ];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...rows.map((r) => [
          r.day ?? '',
          r.label ?? '',
          r.kind ?? '',
          r.client ?? '',
          r.build ?? '',
          r.screen ?? '',
          r.detail ?? '',
          r.count ?? 0,
          r.firstAt ?? '',
          r.lastAt ?? '',
          (r.stack ?? '').split('\n')[0] ?? '',
        ]),
      ],
      sep,
    );
  return (
    <div className={styles.stack}>
      <GlassCard>
        <CardHead
          title="Something’s off"
          sub={notes.length ? `${notes.length} in this period, newest first` : 'None in this period'}
        />
        {notes.length > 0 && (
          <ul className={styles.notes}>
            {notes.map((n, i) => (
              <li key={`${n.key}-${n.at}-${i}`} className={styles.note}>
                <span className="label">
                  {n.label} · {atText(n.at)} · {clientText(n.client)}
                  {n.screen ? ` · ${n.screen}` : ''}
                  {n.build ? ` · ${n.build}` : ''}
                </span>
                <p>{n.words || <span className={styles.muted}>No words, just the button.</span>}</p>
                {n.screenshotRef && <NoteScreenshot screenshotRef={n.screenshotRef} />}
                {(n.problems ?? []).length > 0 && (
                  <ul>
                    {(n.problems ?? []).map((q, j) => (
                      <li key={j}>
                        {kindText(q.kind)} on {q.screen || 'an unknown screen'}
                        {q.detail ? `: ${q.detail}` : ''}
                        {(q.count ?? 1) > 1 ? ` (${q.count} times)` : ''}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            ))}
          </ul>
        )}
        <p className={styles.foot}>
          Each note lists the problems its sender met in the ten minutes before it. The words are the person’s
          own; everything else is stripped of numbers and quoted text. A screenshot, when they sent one, may
          show their health data: it opens only when you ask, each look is recorded, and it’s deleted after 30
          days.
        </p>
      </GlassCard>
      <GlassCard>
        <CardHead
          title="Problems"
          sub={`${rows.length} ${rows.length === 1 ? 'problem' : 'problems'}, seen ${total} times in this period`}
          actions={<TableActions text={text} fileName="relentless-problems" />}
        />
        <div className={styles.bar}>
          <Segmented label="Kind" size="small" segments={FILTERS} value={filter} onChange={setFilter} />
        </div>
        {rows.length === 0 ? (
          <p className={styles.empty}>No problems of this kind in the period.</p>
        ) : (
          <div className={styles.scroll}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th scope="col">Last seen</th>
                  <th scope="col">Person</th>
                  <th scope="col">Kind</th>
                  <th scope="col">Client</th>
                  <th scope="col">Screen</th>
                  <th scope="col">Detail</th>
                  <th scope="col">Times</th>
                  <th scope="col">Build</th>
                  <th scope="col">Stack</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r, i) => {
                  const id = `${r.key}-${r.day}-${i}`;
                  const shown = open === id;
                  return (
                    <Fragment key={id}>
                      <tr>
                        <th scope="row">{atText(r.lastAt)}</th>
                        <td>{r.label}</td>
                        <td className={r.kind === 'crash' || r.kind === 'server' ? styles.warn : undefined}>
                          {kindText(r.kind)}
                        </td>
                        <td>{clientText(r.client)}</td>
                        <td>{r.screen || '–'}</td>
                        <td className={styles.wrap}>{r.detail || '–'}</td>
                        <td>{r.count}</td>
                        <td>{r.build || '–'}</td>
                        <td>
                          {r.stack ? (
                            <button
                              type="button"
                              className={styles.linkButton}
                              aria-expanded={shown}
                              onClick={() => setOpen(shown ? null : id)}
                            >
                              {shown ? 'Hide' : 'Show'}
                            </button>
                          ) : (
                            '–'
                          )}
                        </td>
                      </tr>
                      {shown && (
                        <tr>
                          <td colSpan={9}>
                            <pre className={styles.stackText}>{r.stack}</pre>
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
        <p className={styles.foot}>
          The same problem for the same person on the same day is one row with a count. Kept for 90 days. Demo
          accounts show as Demo.
        </p>
      </GlassCard>
    </div>
  );
}

// ---- First run (FR-ADM-17) ----

function returnedText(days: number | null | undefined): string {
  if (days == null) return '–';
  return days === 1 ? 'next day' : `${days} days`;
}

export function FirstRunView() {
  const firstRun = useFirstRun();
  const f = firstRun.data;
  if (!f) return <Loading error={firstRun.error} />;
  const steps = f.steps ?? [];
  const rows: FirstRunRow[] = f.rows ?? [];
  const header = [
    'Person',
    'Joined',
    'Before recording',
    'Agreed to the terms',
    'Connected a device',
    'Set a goal',
    'Saw a goal',
    'Logged something',
    'Came back, days',
  ];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...rows.map((r) => [
          r.label ?? '',
          r.joinedOn ?? '',
          r.beforeRecording ? 'yes' : '',
          r.consentMinutes ?? '',
          r.deviceMinutes ?? '',
          r.goalSetMinutes ?? '',
          r.goalSeenMinutes ?? '',
          r.loggedMinutes ?? '',
          r.returnedDays ?? '',
        ]),
      ],
      sep,
    );
  return (
    <div className={styles.stack}>
      <GlassCard>
        <CardHead
          title="First run"
          sub={`${f.people ?? 0} people who joined ${dayText(f.from)} to ${dayText(f.to)}`}
        />
        {steps.length === 0 || !f.people ? (
          <p className={styles.empty}>Nobody joined in this period.</p>
        ) : (
          <div className={styles.funnel}>
            {steps.map((s) => {
              const of = s.of ?? 0;
              const reached = s.reached ?? 0;
              return (
                <div key={s.key} className={styles.funnelRow}>
                  <span>{s.label}</span>
                  <span className={styles.funnelBar} aria-hidden>
                    <span style={{ width: `${of ? (reached / of) * 100 : 0}%` }} />
                  </span>
                  <span>
                    {reached} of {of} · {share(reached, of)}
                    <span className={styles.muted}>
                      {s.medianMinutes != null
                        ? ` · ${s.key === 'returned' ? returnedText(Math.round(s.medianMinutes / 1440)) : minutesText(s.medianMinutes)}`
                        : ''}
                    </span>
                  </span>
                </div>
              );
            })}
          </div>
        )}
        <p className={styles.foot}>
          Times are the middle person&apos;s, from joining. Connecting a device and seeing a goal were only
          recorded from 4 December 2026, so people who joined before then aren&apos;t counted for those two.
        </p>
      </GlassCard>
      <GlassCard>
        <CardHead
          title="Person by person"
          sub="Time from joining to each step, newest first"
          actions={<TableActions text={text} fileName="relentless-first-run" />}
        />
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Person</th>
                <th scope="col">Joined</th>
                <th scope="col">Terms</th>
                <th scope="col">Device</th>
                <th scope="col">Goal set</th>
                <th scope="col">Goal seen</th>
                <th scope="col">Logged</th>
                <th scope="col">Came back</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.key}>
                  <th scope="row">{r.label}</th>
                  <td className={r.beforeRecording ? styles.saved : undefined}>{dayText(r.joinedOn)}</td>
                  <td>{minutesText(r.consentMinutes)}</td>
                  <td>{r.beforeRecording ? '·' : minutesText(r.deviceMinutes)}</td>
                  <td>{minutesText(r.goalSetMinutes)}</td>
                  <td>{r.beforeRecording ? '·' : minutesText(r.goalSeenMinutes)}</td>
                  <td>{minutesText(r.loggedMinutes)}</td>
                  <td>{returnedText(r.returnedDays)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className={styles.foot}>
          – hasn&apos;t happened yet. · wasn&apos;t recorded then. Joining dates in italics are from before
          recording began.
        </p>
      </GlassCard>
    </div>
  );
}
