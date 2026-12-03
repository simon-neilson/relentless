import { useState, type FormEvent } from 'react';
import { Bar } from '../../ui/Bar';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { useSaveSetting } from '../settings/data';
import {
  ALL_TIME,
  aud,
  dayName,
  lastMonthKey,
  monthKey,
  monthName,
  savingName,
  taskName,
  tokens,
  useUsage,
  type CacheSaving,
  type OwnAiSpend,
  type Usage,
  type UsageMonth,
} from './data';
import styles from './Usage.module.css';

type Choice = 'this' | 'last' | 'all' | '';

/**
 * What the AI costs, by task (FR-AI-05), and the monthly budget (FR-SET-04), as on the phone. The
 * budget starts again each month, but the use it counted is kept, so the history lists every month.
 */
export default function UsagePage() {
  /** A yyyy-MM month, {@link ALL_TIME}, or null for this month. */
  const [period, setPeriod] = useState<string | null>(null);
  const thisMonth = monthKey(new Date());
  const lastMonth = lastMonthKey();
  const show = (next: string | null) => setPeriod(next === thisMonth ? null : next);
  const usage = useUsage(period);
  const choice: Choice =
    period == null ? 'this' : period === ALL_TIME ? 'all' : period === lastMonth ? 'last' : '';
  const label = period == null ? 'This month' : period === ALL_TIME ? 'All time' : monthName(period);

  return (
    <Page title="AI usage">
      <div className={styles.column}>
        {usage.isError && (
          <GlassCard className={styles.card}>
            <p>Your AI usage couldn’t be loaded.</p>
            <div>
              <Button onClick={() => void usage.refetch()}>Try again</Button>
            </div>
          </GlassCard>
        )}
        {usage.isPending && <p className="muted">Loading your AI usage…</p>}
        {usage.data && (
          <>
            <BudgetCard usage={usage.data} />
            <HistoryCard months={usage.data.months ?? []} selected={period ?? thisMonth} onSelect={show} />
            <Segmented<Choice>
              label="Period"
              segments={[
                { value: 'this', label: 'This month' },
                { value: 'last', label: 'Last month' },
                { value: 'all', label: 'All time' },
              ]}
              value={choice}
              onChange={(next) => show(next === 'this' ? null : next === 'last' ? lastMonth : ALL_TIME)}
            />
            <TasksCard usage={usage.data} period={label} thisMonth={period == null} />
            {(usage.data.cache?.length ?? 0) > 0 && (
              <SavingsCard savings={usage.data.cache ?? []} period={label} />
            )}
            {(usage.data.ownAi?.length ?? 0) > 0 && (
              <OwnAiCard used={usage.data.ownAi ?? []} period={label} />
            )}
          </>
        )}
      </div>
    </Page>
  );
}

function BudgetCard({ usage }: { usage: Usage }) {
  const budget = usage.budget;
  const percent = budget?.percentUsed ?? 0;
  const [editing, setEditing] = useState(false);
  const [amount, setAmount] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const save = useSaveSetting();

  function open() {
    setAmount(budget?.limitAud == null ? '' : String(budget.limitAud));
    setProblem(null);
    setEditing(true);
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    const value = Number(amount);
    if (amount.trim() === '' || !Number.isFinite(value) || value < 0 || value > 1000) {
      setProblem('Between A$0 and A$1,000 a month.');
      return;
    }
    save.mutate(
      { key: 'ai.monthlyBudgetAud', value },
      {
        onSuccess: () => setEditing(false),
        onError: () => setProblem('That didn’t save. Try again.'),
      },
    );
  }

  const note =
    budget?.state === 'PAUSED'
      ? `Used up: AI features are paused until ${dayName(budget.resetsOn)}, or until you raise the budget.`
      : budget?.state === 'WARNING'
        ? `You’ve used ${percent}% of this month’s AI budget.`
        : `Starts again on ${dayName(budget?.resetsOn)}.`;

  return (
    <GlassCard hero className={styles.card} aria-labelledby="budget-title">
      <h2 id="budget-title" className="label">
        This month’s AI budget
      </h2>
      <p className={styles.spent}>
        A${aud(budget?.spentAud)} of A${aud(budget?.limitAud)}
      </p>
      <Bar
        value={percent / 100}
        tone={budget?.state === 'OK' ? 'brand' : 'warn'}
        label={`${percent}% of the budget used`}
      />
      <p className="muted">{note}</p>
      {editing ? (
        <form className={styles.budgetForm} onSubmit={submit}>
          <label className={styles.field}>
            <span>Monthly budget (A$)</span>
            <input
              className={styles.input}
              inputMode="decimal"
              value={amount}
              autoFocus
              aria-invalid={problem != null}
              onChange={(e) => setAmount(e.target.value)}
            />
          </label>
          <Button variant="primary" type="submit" disabled={save.isPending}>
            Save
          </Button>
          <Button variant="ghost" onClick={() => setEditing(false)}>
            Cancel
          </Button>
          {problem ? (
            <p className={styles.problem} role="alert">
              {problem}
            </p>
          ) : (
            <p className="muted caption">Between A$0 and A$1,000 a month</p>
          )}
        </form>
      ) : (
        <div>
          <Button variant="ghost" onClick={open}>
            Change budget
          </Button>
        </div>
      )}
    </GlassCard>
  );
}

/** Every month with AI use, newest first, and all of it together. Choosing one shows it below. */
function HistoryCard({
  months,
  selected,
  onSelect,
}: {
  months: UsageMonth[];
  selected: string;
  onSelect: (period: string) => void;
}) {
  const total = months.reduce<{ cost: number; saved: number; calls: number }>(
    (sum, m) => ({
      cost: sum.cost + (m.costAud ?? 0),
      saved: sum.saved + (m.savedAud ?? 0),
      calls: sum.calls + (m.calls ?? 0),
    }),
    { cost: 0, saved: 0, calls: 0 },
  );
  return (
    <GlassCard className={styles.card} aria-labelledby="history-title">
      <h2 id="history-title" className="label">
        By month
      </h2>
      <ul className={styles.rows}>
        {months.map((m) => (
          <HistoryRow
            key={m.month}
            label={monthName(m.month ?? '')}
            cost={m.costAud ?? 0}
            calls={m.calls ?? 0}
            saved={m.savedAud ?? 0}
            selected={m.month === selected}
            onSelect={() => onSelect(m.month ?? '')}
          />
        ))}
        <HistoryRow
          label="All time"
          cost={total.cost}
          calls={total.calls}
          saved={total.saved}
          selected={selected === ALL_TIME}
          onSelect={() => onSelect(ALL_TIME)}
        />
      </ul>
      <p className="muted caption">
        The budget starts again each month. Your AI use is kept for 24 months, so earlier months stay here.
      </p>
    </GlassCard>
  );
}

function HistoryRow(props: {
  label: string;
  cost: number;
  calls: number;
  saved: number;
  selected: boolean;
  onSelect: () => void;
}) {
  return (
    <li>
      <button
        type="button"
        className={styles.historyRow}
        aria-pressed={props.selected}
        onClick={props.onSelect}
      >
        <span className={styles.rowText}>
          <span className={styles.rowLabel}>{props.label}</span>
          <span className="muted caption">
            {props.calls === 1 ? '1 call' : `${props.calls} calls`} · A${aud(props.saved)} saved
          </span>
        </span>
        <span className={styles.amount}>A${aud(props.cost)}</span>
      </button>
    </li>
  );
}

function TasksCard({ usage, period, thisMonth }: { usage: Usage; period: string; thisMonth: boolean }) {
  const tasks = usage.tasks ?? [];
  return (
    <GlassCard className={styles.card} aria-labelledby="tasks-title">
      <h2 id="tasks-title" className="label">
        By task · {period}
      </h2>
      {tasks.length === 0 ? (
        <p className="muted">{thisMonth ? 'No AI use this month yet.' : 'No AI use in this period.'}</p>
      ) : (
        <ul className={styles.rows}>
          {tasks.map((t) => (
            <li key={t.task} className={styles.row}>
              <span className={styles.rowText}>
                <span className={styles.rowLabel}>{taskName(t.task)}</span>
                <span className="muted caption">
                  {t.calls === 1 ? '1 call' : `${t.calls ?? 0} calls`} ·{' '}
                  {((t.averageLatencyMs ?? 0) / 1000).toFixed(1)} s each ·{' '}
                  {Math.round((t.escalationRate ?? 0) * 100)}% escalated · {t.estimatesReused ?? 0} reused
                </span>
              </span>
              <span className={styles.amount}>A${aud(t.costAud)}</span>
            </li>
          ))}
          <li className={styles.row}>
            <span className={`${styles.rowText} ${styles.rowLabel}`}>Total</span>
            <span className={styles.amount}>A${aud(usage.totalCostAud)}</span>
          </li>
        </ul>
      )}
      <p className="muted caption">Costs are estimates from each call’s tokens.</p>
    </GlassCard>
  );
}

/** What reusing earlier estimates saved over the period (FR-AI-05, FR-FOOD-09). */
function SavingsCard({ savings, period }: { savings: CacheSaving[]; period: string }) {
  return (
    <GlassCard className={styles.card} aria-labelledby="savings-title">
      <h2 id="savings-title" className="label">
        Saved by reusing estimates · {period}
      </h2>
      <ul className={styles.rows}>
        {savings.map((s) => (
          <li key={s.task} className={styles.row}>
            <span className={styles.rowText}>
              <span className={styles.rowLabel}>{savingName(s.task)}</span>
              <span className="muted caption">
                {s.hits ?? 0} reused · {s.misses ?? 0} new · {Math.round((s.hitRate ?? 0) * 100)}% reused ·{' '}
                {tokens(s.tokensSaved ?? 0)} tokens saved
              </span>
            </span>
            <span className={styles.amount}>A${aud(s.savedAud)} saved</span>
          </li>
        ))}
      </ul>
      <p className="muted caption">
        Reused means scaled from an earlier estimate instead of asking the AI again. Each reuse counts as one
        average call saved.
      </p>
    </GlassCard>
  );
}

/** Calls on your own AI, apart from Relentless's (FR-OWN-09): by provider and model, in tokens. */
function OwnAiCard({ used, period }: { used: OwnAiSpend[]; period: string }) {
  return (
    <GlassCard className={styles.card} aria-labelledby="own-ai-usage-title">
      <h2 id="own-ai-usage-title" className="label">
        Your own AI, {period}
      </h2>
      <ul className={styles.rows}>
        {used.map((row) => {
          const provider = row.providerLabel ?? row.provider ?? '';
          return (
            <li key={`${row.provider}-${row.model}`} className={styles.row}>
              <span className={styles.rowText}>
                <span className={styles.rowLabel}>{row.model ? `${provider} · ${row.model}` : provider}</span>
                <span className="muted caption">
                  {tokens(row.inputTokens ?? 0)} tokens in, {tokens(row.outputTokens ?? 0)} out
                </span>
              </span>
              <span className={styles.amount}>{row.calls === 1 ? '1 call' : `${row.calls ?? 0} calls`}</span>
            </li>
          );
        })}
      </ul>
      <p className="muted caption">
        These ran on your own account with your provider, so they cost Relentless nothing and don’t count
        toward your budget. Your provider bills you for them.
      </p>
    </GlassCard>
  );
}
