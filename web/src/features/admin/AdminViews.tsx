import { Fragment } from 'react';
import { GlassCard } from '../../ui/GlassCard';
import { Segmented } from '../../ui/Segmented';
import { TableActions } from '../../ui/TableActions';
import { parseIsoDate, today } from '../../lib/dates';
import { whole } from '../../lib/format';
import { DayChart } from './DayChart';
import {
  aud,
  latency,
  share,
  tableText,
  tokens,
  useAiUsage,
  useEngagement,
  useOverview,
  usePeople,
  useRetention,
  type AiFigures,
  type AiGroup,
  type Dimension,
  type OwnAiProvider,
  type Period,
  type Person,
  type RetentionRow,
} from './data';
import styles from './Admin.module.css';

const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

export function dayText(iso: string | null | undefined): string {
  const day = parseIsoDate(iso);
  return day ? shortDay.format(day) : '–';
}

/** Today, Yesterday, 3 days ago. */
export function sinceText(iso: string | null | undefined, now: Date = new Date()): string {
  const day = parseIsoDate(iso);
  if (!day) return 'Never';
  const days = Math.round((today(now).getTime() - day.getTime()) / 86_400_000);
  if (days <= 0) return 'Today';
  if (days === 1) return 'Yesterday';
  return `${days} days ago`;
}

export const CLIENTS: Record<string, string> = {
  android: 'Android',
  ios: 'iPhone',
  web: 'Web',
  other: 'Other',
};

export function Loading({ error }: { error?: Error | null }) {
  return <p className={styles.empty}>{error ? `Couldn't load this: ${error.message}` : 'Loading…'}</p>;
}

function Tile({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <GlassCard className={styles.tile}>
      <span className="label">{label}</span>
      <span className={styles.tileValue}>{value}</span>
      {note && <span className={styles.tileNote}>{note}</span>}
    </GlassCard>
  );
}

export function CardHead({
  title,
  sub,
  actions,
}: {
  title: string;
  sub?: string;
  actions?: React.ReactNode;
}) {
  return (
    <div className={styles.cardHead}>
      <h2>{title}</h2>
      {sub && <span className={styles.sub}>{sub}</span>}
      {actions && <div className={styles.actions}>{actions}</div>}
    </div>
  );
}

// ---- Overview (FR-ADM-06) ----

export function OverviewView({ period }: { period: Period }) {
  const overview = useOverview(period);
  const o = overview.data;
  if (!o) return <Loading error={overview.error} />;
  const r = o.retention;
  const ai = o.ai;
  return (
    <div className={styles.stack}>
      <GlassCard className={styles.headline}>
        <span className="label">The headline: checking goals in week 4</span>
        <span className={styles.tileValue}>
          {r?.eligible ? `${r.goalCheck3Week4 ?? 0} of ${r.eligible}` : '–'}
        </span>
        <span className={styles.tileNote}>
          {r?.eligible
            ? `${share(r.goalCheck3Week4, r.eligible)} of the people four weeks past joining checked their goals on 3 or more days in their fourth week.`
            : 'Nobody is four weeks past joining yet. The retention grid below shows goal-check days week by week.'}
        </span>
      </GlassCard>
      <div className={styles.tiles}>
        <Tile
          label="Active, last 7 days"
          value={`${o.active7 ?? 0} of ${o.people ?? 0}`}
          note={`Today ${o.activeToday ?? 0} · last 28 days ${o.active28 ?? 0}`}
        />
        <Tile
          label="Stickiness"
          value={`${o.stickinessPercent ?? 0}%`}
          note="Daily active ÷ active in the period"
        />
        <Tile
          label="Retention at week 4"
          value={r?.eligible ? `${r.activeWeek4 ?? 0} of ${r.eligible} active` : '–'}
          note={
            r?.eligible
              ? `${r.goalCheckWeek4 ?? 0} of ${r.eligible} checked their goals in week 4`
              : 'Nobody is four weeks past joining yet'
          }
        />
        <Tile
          label="AI per active person"
          value={`${aud(ai?.costPerActivePersonMonthAud)} / mo`}
          note="This period, scaled to a month"
        />
        <Tile
          label="AI this month"
          value={aud(ai?.monthToDateAud)}
          note={`Projected ${aud(ai?.projectedMonthAud)} · most for one person ${aud(ai?.highestPersonMonthAud)}${
            ai?.ceilingAud != null ? ` · ceiling ${aud(ai.ceilingAud)}` : ''
          }`}
        />
      </div>
      <GlassCard>
        <CardHead title="Active people and AI cost by day" sub={`${dayText(o.from)} to ${dayText(o.to)}`} />
        <DayChart days={o.days ?? []} />
      </GlassCard>
      <RetentionGrid />
      <PeopleTable />
    </div>
  );
}

// ---- Retention grid (FR-ADM-08) ----

export function RetentionGrid() {
  const retention = useRetention();
  const rows: RetentionRow[] = retention.data?.rows ?? [];
  const weeks = Math.max(4, ...rows.map((r) => r.weeks?.length ?? 0));
  const header = ['Person', 'Joined', ...Array.from({ length: weeks }, (_, i) => `Week ${i + 1}`)];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...rows.map((r) => [
          r.label ?? '',
          r.joinedOn ?? '',
          ...Array.from({ length: weeks }, (_, i) => r.weeks?.[i]?.activeDays ?? ''),
        ]),
      ],
      sep,
    );
  return (
    <GlassCard>
      <CardHead
        title="Retention by week since joining"
        sub="Active days per week"
        actions={<TableActions text={text} fileName="relentless-retention" />}
      />
      {!retention.data ? (
        <Loading error={retention.error} />
      ) : (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                {header.map((h, i) => (
                  <th key={h} scope="col" className={i === 5 ? styles.week4 : undefined}>
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.key}>
                  <th scope="row">{r.label}</th>
                  <td>{dayText(r.joinedOn)}</td>
                  {Array.from({ length: weeks }, (_, i) => {
                    const w = r.weeks?.[i];
                    const outline = i === 3 ? styles.week4 : '';
                    if (!w) {
                      return (
                        <td key={i} className={`${outline} ${styles.muted}`}>
                          ·
                        </td>
                      );
                    }
                    return (
                      <td key={i} className={`${outline} ${w.fromSavedChanges ? styles.saved : ''}`}>
                        {w.activeDays}{' '}
                        {w.fromSavedChanges ? null : w.goalCheck ? (
                          <span
                            className={styles.good}
                            aria-label={
                              (w.goalCheckDays ?? 0) > 1
                                ? `saw their goals on ${w.goalCheckDays} days`
                                : 'saw their goals'
                            }
                          >
                            ●{(w.goalCheckDays ?? 0) > 1 ? w.goalCheckDays : ''}
                          </span>
                        ) : (
                          <span className={styles.muted} aria-label="didn't see their goals">
                            ○
                          </span>
                        )}
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className={styles.foot}>
        Each cell is active days in that week since the person joined. ● saw their goals&apos; progress that
        week, with the number of days when more than one (●3 is the headline&apos;s mark), ○ didn&apos;t. Week
        4 is outlined. Weeks in italics are from before use was counted, read from saved changes, so they
        can&apos;t show goal checks.
      </p>
    </GlassCard>
  );
}

// ---- People (FR-ADM-07) ----

function budgetShare(p: Person): number {
  return p.budgetAud ? (p.aiMonthAud ?? 0) / p.budgetAud : 0;
}

export function PeopleTable() {
  const people = usePeople();
  const rows = people.data?.people ?? [];
  const header = [
    'Person',
    'Joined',
    'Last active',
    'Active days, 7',
    'Active days, 28',
    'Weeks active',
    'Goal checks, 28',
    'Clients',
    'AI this month',
    'Budget',
    'Own AI',
  ];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...rows.map((p) => [
          p.label ?? '',
          p.joinedOn ?? '',
          p.lastActiveDay ?? '',
          p.activeDays7 ?? 0,
          p.activeDays28 ?? 0,
          p.weeksActive ?? 0,
          p.goalChecks28 ?? 0,
          (p.clients ?? []).map((c) => CLIENTS[c] ?? c).join(' '),
          p.aiMonthAud ?? 0,
          p.budgetAud ?? 0,
          p.ownAi ?? '',
        ]),
      ],
      sep,
    );
  return (
    <GlassCard>
      <CardHead
        title="People"
        sub="By label, in the order they joined"
        actions={<TableActions text={text} fileName="relentless-people" />}
      />
      {!people.data ? (
        <Loading error={people.error} />
      ) : (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                {header.slice(0, 8).map((h) => (
                  <th key={h} scope="col">
                    {h}
                  </th>
                ))}
                <th scope="col">AI this month · of budget</th>
                <th scope="col">Own AI</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((p) => {
                const used = budgetShare(p);
                const warn = p.aiPaused || used >= 0.8;
                return (
                  <tr key={p.key}>
                    <th scope="row">{p.label}</th>
                    <td>{dayText(p.joinedOn)}</td>
                    <td>{sinceText(p.lastActiveDay)}</td>
                    <td>{p.activeDays7}</td>
                    <td>{p.activeDays28}</td>
                    <td>{p.weeksActive}</td>
                    <td>{p.goalChecks28}</td>
                    <td>{(p.clients ?? []).map((c) => CLIENTS[c] ?? c).join(', ') || '–'}</td>
                    <td className={warn ? styles.warn : undefined}>
                      {aud(p.aiMonthAud)} of {aud(p.budgetAud)}
                      {p.aiPaused && ' · paused'}
                      <span className={`${styles.meter} ${warn ? styles.warnMeter : ''}`} aria-hidden>
                        <span style={{ width: `${Math.min(100, used * 100)}%` }} />
                      </span>
                    </td>
                    <td>{p.ownAi ?? '–'}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      <p className={styles.foot}>
        Budgets are each person&apos;s own, capped by the ceiling. Amber at 80% of the budget, where the
        person is warned.
      </p>
    </GlassCard>
  );
}

// ---- Engagement (FR-ADM-08) ----

function changeText(now: number, before: number): string {
  if (!before) return now ? 'new' : '–';
  const pct = Math.round(((now - before) / before) * 100);
  return `${pct > 0 ? '▲' : pct < 0 ? '▼' : ''} ${Math.abs(pct)}%`.trim();
}

export function EngagementView({ period }: { period: Period }) {
  const engagement = useEngagement(period);
  const e = engagement.data;
  if (!e) return <Loading error={engagement.error} />;
  const functions = e.functions ?? [];
  const clients = e.clients ?? [];
  const header = ['Function', 'People', 'Requests', 'Before', 'Change', 'Share of active days'];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...functions.map((f) => [
          f.label ?? '',
          f.people ?? 0,
          f.requests ?? 0,
          f.previousRequests ?? 0,
          changeText(f.requests ?? 0, f.previousRequests ?? 0),
          `${f.activeDaySharePercent ?? 0}%`,
        ]),
      ],
      sep,
    );
  return (
    <div className={styles.columns}>
      <GlassCard>
        <CardHead
          title="Use by function"
          sub={`${dayText(e.from)} to ${dayText(e.to)}, against the same length before`}
          actions={<TableActions text={text} fileName="relentless-engagement" />}
        />
        {functions.length === 0 ? (
          <p className={styles.empty}>Nothing counted in this period.</p>
        ) : (
          <div className={styles.scroll}>
            <table className={styles.table}>
              <thead>
                <tr>
                  {header.map((h) => (
                    <th key={h} scope="col">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {functions.map((f) => (
                  <tr key={f.key}>
                    <th scope="row">{f.label}</th>
                    <td>{f.people}</td>
                    <td>{whole(f.requests)}</td>
                    <td className={styles.muted}>{whole(f.previousRequests)}</td>
                    <td>{changeText(f.requests ?? 0, f.previousRequests ?? 0)}</td>
                    <td>
                      {f.activeDaySharePercent ?? 0}%
                      <span className={styles.meter} aria-hidden>
                        <span style={{ width: `${f.activeDaySharePercent ?? 0}%` }} />
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <p className={styles.foot}>
          Share of active days: of everyone&apos;s active days in the period, the share that used the
          function.
        </p>
      </GlassCard>
      <GlassCard>
        <CardHead title="Clients" />
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Client</th>
              <th scope="col">People</th>
              <th scope="col">Requests</th>
            </tr>
          </thead>
          <tbody>
            {clients.map((c) => (
              <tr key={c.key}>
                <th scope="row">{CLIENTS[c.key ?? ''] ?? c.key}</th>
                <td>{c.people}</td>
                <td>{whole(c.requests)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </GlassCard>
    </div>
  );
}

// ---- AI usage (FR-ADM-09) ----

const DIMENSIONS: { value: Dimension; label: string }[] = [
  { value: 'function', label: 'Function' },
  { value: 'agent', label: 'Agent' },
  { value: 'model', label: 'Model' },
  { value: 'person', label: 'Person' },
  { value: 'day', label: 'Day' },
];

const AI_HEADER = [
  'Calls',
  'Input tok',
  'Output tok',
  'Cache read',
  'Cost',
  'Per call',
  'Mean latency',
  'p95 latency',
  'Escalated',
  'Refused',
];

function figureCells(f: AiFigures | undefined): string[] {
  return [
    whole(f?.calls),
    tokens(f?.inputTokens),
    tokens(f?.outputTokens),
    tokens(f?.cacheReadTokens),
    aud(f?.costAud),
    aud(f?.costPerCallAud, true),
    latency(f?.meanLatencyMs),
    latency(f?.p95LatencyMs),
    share(f?.escalated, f?.calls),
    share(f?.refused, f?.calls),
  ];
}

interface AiProps {
  period: Period;
  by: Dimension;
  then: Dimension | null;
  onChange: (by: Dimension, then: Dimension | null) => void;
}

export function AiView({ period, by, then, onChange }: AiProps) {
  const usage = useAiUsage(period, by, then);
  const u = usage.data;
  const thenOptions = [
    { value: 'none' as const, label: 'None' },
    ...DIMENSIONS.filter((d) => d.value !== by && d.value !== 'day'),
  ];
  const controls = (
    <div className={styles.bar}>
      <span className="label">By</span>
      <Segmented
        label="Group by"
        size="small"
        segments={DIMENSIONS}
        value={by}
        onChange={(value) => onChange(value, then === value ? null : then)}
      />
      <span className="label">Then by</span>
      <Segmented
        label="Then by"
        size="small"
        segments={thenOptions}
        value={then ?? 'none'}
        onChange={(value) => onChange(by, value === 'none' ? null : value)}
      />
    </div>
  );
  if (!u) {
    return (
      <div className={styles.stack}>
        {controls}
        <Loading error={usage.error} />
      </div>
    );
  }
  const t = u.total;
  const groups: AiGroup[] = u.groups ?? [];
  const rows = groups.flatMap((g) => [
    [g.label ?? '', '', ...figureCells(g.figures)],
    ...(g.groups ?? []).map((c) => [g.label ?? '', c.label ?? '', ...figureCells(c.figures)]),
  ]);
  const byLabel = DIMENSIONS.find((d) => d.value === by)?.label ?? by;
  const thenLabel = DIMENSIONS.find((d) => d.value === then)?.label;
  const text = (sep: '\t' | ',') => tableText([[byLabel, thenLabel ?? '', ...AI_HEADER], ...rows], sep);
  return (
    <div className={styles.stack}>
      {controls}
      <div className={styles.tiles}>
        <Tile label="AI cost" value={aud(t?.costAud)} note={`${dayText(u.from)} to ${dayText(u.to)}`} />
        <Tile
          label="Per person"
          value={`${aud(u.costPerPersonMonthAud)} / mo`}
          note={`${u.people ?? 0} people used AI · scaled to a month`}
        />
        <Tile
          label="Calls"
          value={whole(t?.calls)}
          note={`${aud(t?.costPerCallAud)} a call · p95 latency ${latency(t?.p95LatencyMs)}`}
        />
        <Tile
          label="Escalated · refused"
          value={`${share(t?.escalated, t?.calls)} · ${share(t?.refused, t?.calls)}`}
          note="Retried on a stronger model · stopped on a refusal"
        />
        <Tile
          label="Estimates reused"
          value={whole(t?.estimatesReused)}
          note="Food and session burns answered without a call"
        />
      </div>
      <GlassCard>
        <CardHead
          title={
            thenLabel ? `${byLabel}, split by ${thenLabel.toLowerCase()}` : `By ${byLabel.toLowerCase()}`
          }
          sub="Most costly first"
          actions={<TableActions text={text} fileName="relentless-ai-usage" />}
        />
        {groups.length === 0 ? (
          <p className={styles.empty}>No AI calls in this period.</p>
        ) : (
          <div className={styles.scroll}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th scope="col">{thenLabel ? `${byLabel} · ${thenLabel.toLowerCase()}` : byLabel}</th>
                  {AI_HEADER.map((h) => (
                    <th key={h} scope="col">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {groups.map((g) => (
                  <Fragment key={g.key}>
                    <tr className={g.groups?.length ? styles.groupRow : undefined}>
                      <th scope="row">{g.label}</th>
                      {figureCells(g.figures).map((cell, i) => (
                        <td key={i}>{cell}</td>
                      ))}
                    </tr>
                    {(g.groups ?? []).map((c) => (
                      <tr key={`${g.key}/${c.key}`} className={styles.childRow}>
                        <th scope="row">{c.label}</th>
                        {figureCells(c.figures).map((cell, i) => (
                          <td key={i}>{cell}</td>
                        ))}
                      </tr>
                    ))}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <p className={styles.foot}>
          Costs are the ledger&apos;s estimates in A$.
          {(u.demo?.calls ?? 0) > 0 &&
            ` Demo accounts are left out: their AI made ${whole(u.demo?.calls)} calls costing ${aud(u.demo?.costAud)}.`}
        </p>
      </GlassCard>
      <OwnAiCard providers={u.ownAi ?? []} />
    </div>
  );
}

/** Calls people made on their own AI (FR-OWN-09): counted, never costed, and kept out of the totals. */
function OwnAiCard({ providers }: { providers: OwnAiProvider[] }) {
  if (providers.length === 0) return null;
  const header = ['Provider', 'People', 'Calls', 'Input tokens', 'Output tokens'];
  const text = (sep: '\t' | ',') =>
    tableText(
      [
        header,
        ...providers.map((p) => [
          p.label ?? '',
          p.people ?? 0,
          p.calls ?? 0,
          p.inputTokens ?? 0,
          p.outputTokens ?? 0,
        ]),
      ],
      sep,
    );
  return (
    <GlassCard>
      <CardHead
        title="On people's own AI"
        sub="Not in the costs above: their provider bills them"
        actions={<TableActions text={text} fileName="relentless-own-ai" />}
      />
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              {header.map((h) => (
                <th key={h} scope="col">
                  {h}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {providers.map((p) => (
              <tr key={p.key}>
                <th scope="row">{p.label}</th>
                <td>{whole(p.people)}</td>
                <td>{whole(p.calls)}</td>
                <td>{tokens(p.inputTokens)}</td>
                <td>{tokens(p.outputTokens)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </GlassCard>
  );
}
