import { useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { Check, ChevronRight, RotateCcw, Trash2 } from 'lucide-react';
import { addDays, isoDate, parseIsoDate, today } from '../../lib/dates';
import { Bar } from '../../ui/Bar';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { StatusChip } from '../../ui/StatusChip';
import { TableActions } from '../../ui/TableActions';
import { GOAL_STATUS, goalTone } from '../today/Cards';
import { useGoals } from '../today/data';
import {
  categoryBar,
  money,
  monthGone,
  recordsText,
  toReview,
  useAddMoneyAccount,
  useMoneyBudgets,
  useMoneyBatch,
  useMoneyCategories,
  useMoneyRecords,
  useMoneySettings,
  useMoneySummary,
  useTurnMoneyOn,
  useUndoMoney,
  type BatchAction,
  type MoneyAccount,
  type MoneyAccountKind,
  type MoneyCategory,
  type MoneyRecord,
  type MoneySummary,
} from './data';
import { BudgetEditor } from './MoneyBudget';
import { MoneyFile } from './MoneyFile';
import styles from './Money.module.css';

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const longDay = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });

const showDay = (iso: string | null | undefined, format = dayFormat) => {
  const day = parseIsoDate(iso);
  return day ? format.format(day) : '';
};

/** Money on the desk (FR-MON-12, FR-WEB-09), at You › Money. */
export default function MoneyPage() {
  return (
    <Page title="Money">
      <MoneyDesk />
    </Page>
  );
}

/**
 * The Money screen on the desk (FR-MON-12, FR-WEB-09): the money month, money goals, spending
 * against the usual and accounts, then every record as a table that can be filtered,
 * multi-selected and placed, confirmed or deleted in bulk, each as one change with Undo. Also
 * shown above the sessions of a category whose panel is Money (FR-MON-13).
 */
export function MoneyDesk() {
  const settings = useMoneySettings();
  const on = settings.data?.enabled === true;
  const day = isoDate(today());
  const summary = useMoneySummary(day, on);
  const categories = useMoneyCategories(on);
  const currency = settings.data?.homeCurrency ?? 'AUD';

  if (settings.isPending) return <p className="muted">Loading Money…</p>;
  if (settings.isError) return <p className="muted">Money couldn’t load.</p>;
  if (!on) return <TurnOn />;

  const list = (categories.data?.categories ?? []).filter((c) => !c.archived);
  return (
    <div className={styles.desk}>
      <div className={styles.top}>
        {summary.data && <Month summary={summary.data} day={day} currency={currency} categories={list} />}
        {summary.data && <ByCategory summary={summary.data} day={day} currency={currency} />}
        {summary.data && (
          <Accounts
            accounts={summary.data.accounts ?? []}
            kinds={settings.data?.accountKinds ?? []}
            currency={currency}
          />
        )}
      </div>
      {summary.isError && <p className="muted">This month’s figures couldn’t load.</p>}
      {summary.data && (
        <MoneyFile accounts={summary.data.accounts ?? []} categories={list} currency={currency} />
      )}
      <Records
        summary={summary.data}
        accounts={summary.data?.accounts ?? []}
        categories={list}
        currency={currency}
      />
    </div>
  );
}

function TurnOn() {
  const turnOn = useTurnMoneyOn();
  return (
    <GlassCard className={styles.card} aria-labelledby="money-off">
      <h2 id="money-off" className={styles.title}>
        Track money
      </h2>
      <p className="muted">
        Spending, budgets and saving goals, from files from your bank or records you type. Money stays off
        until you turn it on, and turning it off later keeps your records.
      </p>
      <div>
        <Button variant="primary" disabled={turnOn.isPending} onClick={() => turnOn.mutate()}>
          {turnOn.isPending ? 'Turning on…' : 'Turn on Money'}
        </Button>
      </div>
      {turnOn.isError && <p className={styles.error}>Money couldn’t be turned on. Try again.</p>}
    </GlassCard>
  );
}

function Month({
  summary,
  day,
  currency,
  categories,
}: {
  summary: MoneySummary;
  day: string;
  currency: string;
  categories: MoneyCategory[];
}) {
  const [editing, setEditing] = useState(false);
  const [told, setTold] = useState<string | null>(null);
  const budgets = useMoneyBudgets(true);
  const goals = (useGoals(day).data?.goals ?? []).filter((g) => g.metric?.startsWith('money.'));
  // The budget this money month is judged by, as on the phone.
  const budget = goals.find((g) => g.metric?.startsWith('money.budget.') && g.cadence === 'MONTHLY');
  const budgetView = budget
    ? (budgets.data?.budgets ?? []).find((b) => b.metric === budget.metric)
    : undefined;
  const others = goals.filter((g) => g !== budget);
  const to = parseIsoDate(summary.to);
  const now = parseIsoDate(day);
  const daysLeft = to && now ? Math.round((to.getTime() - now.getTime()) / 86_400_000) + 1 : null;
  const missing = summary.missing ?? [];
  const note =
    summary.judgedTo == null
      ? 'No account is loaded for this month yet, so nothing is judged.'
      : missing.length > 0
        ? `Judged to ${showDay(summary.judgedTo)}: ${missing.join(', ')} not loaded since.`
        : null;
  return (
    <GlassCard hero className={styles.card} aria-labelledby="money-month">
      <h2 id="money-month" className="label muted">
        Money month · {showDay(summary.from)} to {showDay(summary.to)}
      </h2>
      <p className={styles.figure}>
        {money(summary.spentCents, currency, true)}{' '}
        <span className="muted">
          {budget?.target != null ? `spent of ${money(budget.target * 100, currency, true)}` : 'spent'}
        </span>
      </p>
      <p className="muted">
        {money(summary.inCents, currency, true)} in
        {daysLeft != null && daysLeft > 0 && ` · ${daysLeft === 1 ? '1 day left' : `${daysLeft} days left`}`}
      </p>
      {budget && (
        <Link to={`/goals/${budget.id}`} className={styles.goal}>
          <Bar
            goal
            value={budget.target ? (budget.value ?? 0) / budget.target : 0}
            tone={goalTone(budget.status) === 'warn' ? 'warn' : 'brand'}
            severity={budget.severity ?? 0}
            label={`${budget.name}: ${GOAL_STATUS[budget.status ?? ''] ?? ''}`}
            pace={budget.expected != null && budget.target ? budget.expected / budget.target : null}
          />
          <StatusChip tone={goalTone(budget.status)} severity={budget.severity ?? 0}>
            {GOAL_STATUS[budget.status ?? ''] ?? budget.status}
          </StatusChip>
        </Link>
      )}
      {note && <p className="caption muted">{note}</p>}
      {editing ? (
        <BudgetEditor
          budget={budgetView ?? null}
          categories={categories}
          currency={currency}
          onDone={(outcome) => {
            setEditing(false);
            setTold(outcome === 'saved' ? 'Budget saved.' : outcome === 'removed' ? 'Budget removed.' : null);
          }}
        />
      ) : (
        <div className={styles.head}>
          <Button
            disabled={budget != null && budgetView == null}
            onClick={() => {
              setTold(null);
              setEditing(true);
            }}
          >
            {budget ? 'Change budget' : 'Set a budget'}
          </Button>
          {told && (
            <span role="status" className="muted">
              {told}
            </span>
          )}
        </div>
      )}
      {others.length > 0 && (
        <>
          <h3 className="label muted">Your money goals</h3>
          <ul className={styles.plain}>
            {others.map((g) => (
              <li key={g.id}>
                <Link to={`/goals/${g.id}`} className={styles.goalRow}>
                  <span className={styles.grow}>{g.name}</span>
                  <StatusChip tone={goalTone(g.status)} severity={g.severity ?? 0}>
                    {GOAL_STATUS[g.status ?? ''] ?? g.status}
                  </StatusChip>
                  <ChevronRight aria-hidden size={16} />
                </Link>
              </li>
            ))}
          </ul>
        </>
      )}
    </GlassCard>
  );
}

function ByCategory({ summary, day, currency }: { summary: MoneySummary; day: string; currency: string }) {
  const figures = (summary.byCategory ?? []).filter(
    (f) => (f.spentCents ?? 0) > 0 || (f.usualCents ?? 0) > 0,
  );
  const biggest = Math.max(1, ...figures.map((f) => f.spentCents ?? 0));
  const gone = monthGone(summary.from, summary.to, summary.judgedTo ?? day);
  const hasUsual = figures.some((f) => f.usualCents != null);
  return (
    <GlassCard className={styles.card} aria-labelledby="money-by-category">
      <h2 id="money-by-category" className="label muted">
        Spending against your usual
      </h2>
      {figures.length === 0 && <p className="muted">No spending this month yet.</p>}
      <ul className={styles.bars}>
        {figures.map((f) => {
          const bar = categoryBar(f, biggest, gone);
          return (
            <li key={f.categoryId} className={styles.barRow}>
              <span className={styles.barName}>{f.name}</span>
              <Bar
                value={bar.value}
                tone={bar.ahead ? 'warn' : 'brand'}
                label={`${f.name}: ${money(f.spentCents, currency, true)}${
                  f.usualCents != null ? ` of a usual ${money(f.usualCents, currency, true)}` : ''
                }`}
              />
              <span className={styles.amount}>{money(f.spentCents, currency, true)}</span>
              <span className={`caption muted ${styles.amount}`}>
                {f.usualCents != null ? `usual ${money(f.usualCents, currency, true)}` : ''}
              </span>
            </li>
          );
        })}
      </ul>
      <p className="caption muted">
        {hasUsual
          ? 'Bars show this month so far against your usual month, the median of your last six loaded months. Orange is ahead of the month’s pace.'
          : 'Your usual month shows once a month before this one is loaded.'}
      </p>
    </GlassCard>
  );
}

function Accounts({
  accounts,
  kinds,
  currency,
}: {
  accounts: MoneyAccount[];
  kinds: MoneyAccountKind[];
  currency: string;
}) {
  const shown = accounts.filter((a) => !a.archived);
  return (
    <GlassCard className={styles.card} aria-labelledby="money-accounts">
      <h2 id="money-accounts" className="label muted">
        Accounts
      </h2>
      {shown.length === 0 && (
        <p className="muted">No accounts yet. Add one, then load a file from your bank or type records.</p>
      )}
      <ul className={styles.plain}>
        {shown.map((a) => (
          <li key={a.id} className={styles.account}>
            <span className={styles.grow}>
              {a.name}
              {a.last4 && <span className="muted"> ··{a.last4}</span>}
              <span className="caption muted">
                {' '}
                ·{' '}
                {a.keptByHand
                  ? 'Typed records'
                  : a.coveredTo
                    ? `to ${showDay(a.coveredTo)}`
                    : 'Not loaded yet'}
              </span>
            </span>
            <span className={styles.amount}>{money(a.balanceCents, currency)}</span>
          </li>
        ))}
      </ul>
      <AddAccount kinds={kinds} />
    </GlassCard>
  );
}

/** Adds an account: a name, its kind, and the last four digits of its number, never the whole number. */
function AddAccount({ kinds }: { kinds: MoneyAccountKind[] }) {
  const [open, setOpen] = useState(false);
  const [name, setName] = useState('');
  const [kind, setKind] = useState('');
  const [last4, setLast4] = useState('');
  const add = useAddMoneyAccount();
  const chosen = kind || kinds[0]?.key || '';
  const fine = name.trim().length > 0 && chosen !== '' && (last4 === '' || /^\d{4}$/.test(last4));
  if (!open) {
    return (
      <div>
        <Button variant="ghost" onClick={() => setOpen(true)}>
          Add an account
        </Button>
      </div>
    );
  }
  return (
    <form
      className={styles.addAccount}
      aria-label="Add an account"
      onSubmit={(e) => {
        e.preventDefault();
        if (!fine) return;
        add.mutate(
          { name: name.trim(), kind: chosen, ...(last4 ? { last4 } : {}) },
          {
            onSuccess: () => {
              setOpen(false);
              setName('');
              setLast4('');
            },
          },
        );
      }}
    >
      <label className={styles.field}>
        <span className="caption muted">Name</span>
        <input value={name} maxLength={60} onChange={(e) => setName(e.target.value)} />
      </label>
      <label className={styles.field}>
        <span className="caption muted">Kind</span>
        <select value={chosen} onChange={(e) => setKind(e.target.value)}>
          {kinds.map((k) => (
            <option key={k.key} value={k.key}>
              {k.name}
            </option>
          ))}
        </select>
      </label>
      <label className={styles.field}>
        <span className="caption muted">Last 4 digits</span>
        <input
          value={last4}
          inputMode="numeric"
          maxLength={4}
          placeholder="Optional"
          onChange={(e) => setLast4(e.target.value.replace(/\D/g, ''))}
        />
      </label>
      <Button type="submit" disabled={!fine || add.isPending}>
        Add
      </Button>
      <Button variant="ghost" onClick={() => setOpen(false)}>
        Cancel
      </Button>
      {add.isError && <p className={styles.error}>That account couldn’t be added. Try again.</p>}
    </form>
  );
}

type Span = 'month' | '90' | '365';
const SPANS: { value: Span; label: string }[] = [
  { value: 'month', label: 'This money month' },
  { value: '90', label: '90 days' },
  { value: '365', label: 'A year' },
];
const TO_REVIEW = 'review';
const NONE = 'none';

interface Done {
  text: string;
  changesetId: string | null;
}

function Records({
  summary,
  accounts,
  categories,
  currency,
}: {
  summary: MoneySummary | undefined;
  accounts: MoneyAccount[];
  categories: MoneyCategory[];
  currency: string;
}) {
  const [params, setParams] = useSearchParams();
  const span: Span = SPANS.some((s) => s.value === params.get('span'))
    ? (params.get('span') as Span)
    : 'month';
  const accountFilter = params.get('account') ?? '';
  const categoryFilter = params.get('category') ?? '';
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [placeIn, setPlaceIn] = useState('');
  const [asking, setAsking] = useState(false);
  const [done, setDone] = useState<Done | null>(null);
  const batch = useMoneyBatch();
  const undo = useUndoMoney();

  const day = today();
  const to = isoDate(day);
  const from =
    span === 'month'
      ? (summary?.from ?? isoDate(addDays(day, -30)))
      : isoDate(addDays(day, -Number(span) + 1));
  const records = useMoneyRecords(from, to, summary != null || span !== 'month');

  const accountNames = useMemo(() => new Map(accounts.map((a) => [a.id ?? '', a.name ?? ''])), [accounts]);
  const categoryNames = useMemo(
    () => new Map(categories.map((c) => [c.id ?? '', c.name ?? ''])),
    [categories],
  );

  const shown = useMemo(() => {
    const words = query.trim().toLowerCase();
    return (records.data?.transactions ?? [])
      .filter((r) => !accountFilter || r.accountId === accountFilter)
      .filter((r) => {
        if (!categoryFilter) return true;
        if (categoryFilter === TO_REVIEW) return toReview(r);
        if (categoryFilter === NONE) return r.categoryId == null && !r.transfer;
        return r.categoryId === categoryFilter;
      })
      .filter((r) => !words || (r.description ?? '').toLowerCase().includes(words))
      .sort((a, b) => (b.occurredOn ?? '').localeCompare(a.occurredOn ?? ''));
  }, [records.data, accountFilter, categoryFilter, query]);

  const picked = shown.filter((r) => r.id && selected.has(r.id));
  const allPicked = shown.length > 0 && picked.length === shown.length;
  const reviewCount = (records.data?.transactions ?? []).filter(toReview).length;

  const set = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    setParams(next, { replace: true });
    setSelected(new Set());
  };

  const run = (ids: string[], action: BatchAction, text: (n: number) => string) => {
    setDone(null);
    batch.mutate(
      { ids, action },
      {
        onSuccess: (result) => {
          setSelected(new Set());
          setDone({ text: text(result.changed ?? 0), changesetId: result.changesetId ?? null });
        },
      },
    );
  };
  const records_ = (n: number) => (n === 1 ? '1 record' : `${n} records`);
  const ids = picked.flatMap((r) => (r.id ? [r.id] : []));

  return (
    <GlassCard className={styles.card} aria-labelledby="money-records">
      <header className={styles.head}>
        <h2 id="money-records" className={styles.title}>
          Records
        </h2>
        {reviewCount > 0 && (
          <button type="button" className={styles.reviewLink} onClick={() => set('category', TO_REVIEW)}>
            {reviewCount === 1 ? '1 to review' : `${reviewCount} to review`}
          </button>
        )}
        <div className={styles.grow} />
        <TableActions
          fileName="relentless-money"
          text={(separator) => recordsText(shown, accountNames, categoryNames, separator)}
        />
      </header>

      <div className={styles.filters}>
        <Segmented
          label="Span"
          size="small"
          segments={SPANS}
          value={span}
          onChange={(value) => set('span', value === 'month' ? '' : value)}
        />
        <label className={styles.field}>
          <span className="caption muted">Account</span>
          <select value={accountFilter} onChange={(e) => set('account', e.target.value)}>
            <option value="">Every account</option>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.name}
              </option>
            ))}
          </select>
        </label>
        <label className={styles.field}>
          <span className="caption muted">Category</span>
          <select value={categoryFilter} onChange={(e) => set('category', e.target.value)}>
            <option value="">Every category</option>
            <option value={TO_REVIEW}>To review</option>
            <option value={NONE}>No category</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </label>
        <label className={styles.field}>
          <span className="caption muted">Find</span>
          <input
            type="search"
            value={query}
            placeholder="What it was"
            onChange={(e) => {
              setQuery(e.target.value);
              setSelected(new Set());
            }}
          />
        </label>
      </div>

      {picked.length > 0 && (
        <div className={styles.bulk} role="toolbar" aria-label="Selected records">
          <strong>{picked.length} selected</strong>
          <label className={styles.field}>
            <span className="visually-hidden">Place in</span>
            <select value={placeIn} onChange={(e) => setPlaceIn(e.target.value)}>
              <option value="">Place in…</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
          <Button
            disabled={!placeIn || batch.isPending}
            onClick={() =>
              run(
                ids,
                { categoryId: placeIn },
                (n) => `Placed ${records_(n)} in ${categoryNames.get(placeIn) ?? ''}.`,
              )
            }
          >
            Place
          </Button>
          <Button
            icon={<Check aria-hidden />}
            disabled={batch.isPending || !picked.some((r) => r.categoryId && !r.categoryConfirmed)}
            onClick={() => run(ids, { confirm: true }, (n) => `Confirmed ${records_(n)}.`)}
          >
            Confirm categories
          </Button>
          <Button icon={<Trash2 aria-hidden />} disabled={batch.isPending} onClick={() => setAsking(true)}>
            Delete
          </Button>
          <Button variant="ghost" onClick={() => setSelected(new Set())}>
            Clear
          </Button>
        </div>
      )}

      {done && (
        <p className={styles.done} role="status">
          {done.text}{' '}
          {done.changesetId && (
            <Button
              variant="ghost"
              icon={<RotateCcw aria-hidden />}
              disabled={undo.isPending}
              onClick={() => undo.mutate(done.changesetId!, { onSuccess: () => setDone(null) })}
            >
              Undo
            </Button>
          )}
        </p>
      )}
      {(batch.isError || undo.isError) && <p className={styles.error}>That didn’t save. Try again.</p>}

      {records.isPending && <p className="muted">Loading your records…</p>}
      {records.isError && <p className="muted">Your records couldn’t load.</p>}
      {records.isSuccess && shown.length === 0 && <p className="muted">No records match.</p>}
      {shown.length > 0 && (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col" className={styles.check}>
                  <input
                    type="checkbox"
                    aria-label="Select every record shown"
                    checked={allPicked}
                    onChange={() =>
                      setSelected(allPicked ? new Set() : new Set(shown.flatMap((r) => (r.id ? [r.id] : []))))
                    }
                  />
                </th>
                <th scope="col">Day</th>
                <th scope="col">What it was</th>
                <th scope="col">Account</th>
                <th scope="col">Category</th>
                <th scope="col" className={styles.amount}>
                  Amount
                </th>
              </tr>
            </thead>
            <tbody>
              {shown.map((r) => (
                <RecordRow
                  key={r.id}
                  record={r}
                  account={accountNames.get(r.accountId ?? '') ?? ''}
                  categories={categories}
                  currency={currency}
                  checked={r.id != null && selected.has(r.id)}
                  busy={batch.isPending}
                  onCheck={() => {
                    const next = new Set(selected);
                    if (r.id && next.has(r.id)) next.delete(r.id);
                    else if (r.id) next.add(r.id);
                    setSelected(next);
                  }}
                  onPlace={(categoryId) =>
                    r.id &&
                    run([r.id], { categoryId }, () => `Placed it in ${categoryNames.get(categoryId) ?? ''}.`)
                  }
                  onConfirm={() => r.id && run([r.id], { confirm: true }, () => 'Confirmed.')}
                />
              ))}
            </tbody>
          </table>
        </div>
      )}

      {asking && (
        <ConfirmDialog
          title={picked.length === 1 ? 'Delete this record?' : `Delete ${picked.length} records?`}
          confirm="Delete"
          cancel="Keep them"
          onCancel={() => setAsking(false)}
          onConfirm={() => {
            setAsking(false);
            run(ids, { delete: true }, (n) => `Deleted ${records_(n)}.`);
          }}
        >
          They come out of your figures and goals. Undo puts them back.
        </ConfirmDialog>
      )}
    </GlassCard>
  );
}

function RecordRow({
  record,
  account,
  categories,
  currency,
  checked,
  busy,
  onCheck,
  onPlace,
  onConfirm,
}: {
  record: MoneyRecord;
  account: string;
  categories: MoneyCategory[];
  currency: string;
  checked: boolean;
  busy: boolean;
  onCheck: () => void;
  onPlace: (categoryId: string) => void;
  onConfirm: () => void;
}) {
  const description = record.description ?? '';
  const suggested = record.categoryId != null && !record.categoryConfirmed && !record.transfer;
  return (
    <tr aria-selected={checked}>
      <td className={styles.check}>
        <input type="checkbox" aria-label={`Select ${description}`} checked={checked} onChange={onCheck} />
      </td>
      <td className={styles.nowrap}>{showDay(record.occurredOn, longDay)}</td>
      <td className={styles.what}>
        {description}
        {record.pending && <span className="caption muted"> · pending</span>}
      </td>
      <td className={styles.nowrap}>{account}</td>
      <td>
        {record.transfer ? (
          <span className="muted">Transfer</span>
        ) : (
          <span className={styles.category}>
            <select
              aria-label={`Category for ${description}`}
              className={suggested ? styles.suggested : undefined}
              value={record.categoryId ?? ''}
              disabled={busy}
              onChange={(e) => e.target.value && onPlace(e.target.value)}
            >
              {record.categoryId == null && <option value="">No category</option>}
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
            {suggested && (
              <Button
                variant="ghost"
                disabled={busy}
                onClick={onConfirm}
                aria-label={`Confirm ${description}`}
              >
                Confirm
              </Button>
            )}
          </span>
        )}
      </td>
      <td className={`${styles.amount} ${(record.amountCents ?? 0) > 0 ? styles.moneyIn : ''}`}>
        {money(record.amountCents, currency)}
      </td>
    </tr>
  );
}
