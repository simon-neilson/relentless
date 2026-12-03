import { useState } from 'react';
import { Plus, X } from 'lucide-react';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { IconButton } from '../../ui/IconButton';
import {
  money,
  NoGoalsSection,
  typedAmount,
  typedCents,
  useRemoveBudget,
  useSaveBudget,
  type MoneyBudget,
  type MoneyBudgetLimit,
  type MoneyCategory,
} from './data';
import styles from './Money.module.css';

/** A limit's choice that stands for everything else: the spending no other limit counts. */
const EVERYTHING = '*';

interface Line {
  key: number;
  category: string;
  amount: string;
}

/**
 * Setting a budget on the desk (FR-MON-11), as the phone's budget sheet does: one goal, each money
 * month spend at most the total of its limits, each limit on a spending category (counting its
 * subcategories) or on everything else. Changing a budget changes its limits; removing it removes
 * its goal and keeps the records.
 */
export function BudgetEditor({
  budget,
  categories,
  currency,
  onDone,
}: {
  budget: MoneyBudget | null;
  categories: MoneyCategory[];
  currency: string;
  onDone: (outcome: 'saved' | 'removed' | null) => void;
}) {
  const spending = categories.filter((c) => c.kind === 'SPENDING');
  const [name, setName] = useState('Monthly budget');
  const [lines, setLines] = useState<Line[]>(() =>
    budget
      ? (budget.limits ?? []).map((l, key) => ({
          key,
          category: l.categoryId ?? EVERYTHING,
          amount: typedAmount(l.limitCents),
        }))
      : [{ key: 0, category: '', amount: '' }],
  );
  const [problem, setProblem] = useState<string | null>(null);
  const [asking, setAsking] = useState(false);
  const save = useSaveBudget();
  const remove = useRemoveBudget();

  const total = lines.reduce((sum, l) => sum + (typedCents(l.amount) ?? 0), 0);
  const set = (key: number, change: Partial<Line>) =>
    setLines(lines.map((l) => (l.key === key ? { ...l, ...change } : l)));
  const used = new Set(lines.map((l) => l.category));

  const submit = () => {
    const limits: MoneyBudgetLimit[] = [];
    for (const line of lines) {
      const cents = typedCents(line.amount);
      if (!line.category || cents == null) {
        setProblem('Give each limit a category and an amount.');
        return;
      }
      limits.push({ categoryId: line.category === EVERYTHING ? null : line.category, limitCents: cents });
    }
    if (limits.length === 0) {
      setProblem('Give each limit a category and an amount.');
      return;
    }
    setProblem(null);
    save.mutate(
      { budgetId: budget?.id ?? null, name: name.trim() || 'Monthly budget', limits },
      {
        onSuccess: () => onDone('saved'),
        onError: (error) =>
          setProblem(
            error instanceof NoGoalsSection
              ? 'Your goals section isn’t ready yet. Open Your coach once, then try again.'
              : 'The budget couldn’t be saved. Try again.',
          ),
      },
    );
  };

  return (
    <form
      className={styles.budget}
      aria-label={budget ? 'Your budget' : 'Set a budget'}
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
    >
      <p className="caption muted">
        One goal: each money month, spend at most the total of these limits. A limit on a category counts its
        subcategories too.
      </p>
      {!budget && (
        <label className={styles.field}>
          <span className="caption muted">Name</span>
          <input value={name} maxLength={80} onChange={(e) => setName(e.target.value)} />
        </label>
      )}
      <ul className={styles.plain}>
        {lines.map((line, index) => (
          <li key={line.key} className={styles.limit}>
            <label className={styles.field}>
              <span className="caption muted">Category</span>
              <select
                aria-label={`Limit ${index + 1} category`}
                value={line.category}
                onChange={(e) => set(line.key, { category: e.target.value })}
              >
                {line.category === '' && <option value="">Choose…</option>}
                {spending.map((c) => (
                  <option key={c.id} value={c.id} disabled={c.id !== line.category && used.has(c.id ?? '')}>
                    {c.name}
                  </option>
                ))}
                <option value={EVERYTHING} disabled={line.category !== EVERYTHING && used.has(EVERYTHING)}>
                  Everything else
                </option>
              </select>
            </label>
            <label className={styles.field}>
              <span className="caption muted">Limit</span>
              <input
                aria-label={`Limit ${index + 1} amount`}
                inputMode="decimal"
                value={line.amount}
                placeholder="0"
                onChange={(e) => set(line.key, { amount: e.target.value })}
              />
            </label>
            <IconButton
              label="Remove this limit"
              disabled={lines.length === 1}
              onClick={() => setLines(lines.filter((l) => l.key !== line.key))}
            >
              <X aria-hidden />
            </IconButton>
          </li>
        ))}
      </ul>
      <div className={styles.head}>
        <Button
          variant="ghost"
          icon={<Plus aria-hidden />}
          onClick={() =>
            setLines([
              ...lines,
              { key: Math.max(0, ...lines.map((l) => l.key)) + 1, category: '', amount: '' },
            ])
          }
        >
          Add a limit
        </Button>
        <span className={styles.grow} />
        <strong>Total {money(total, currency, true)} a month</strong>
      </div>
      {problem && (
        <p className={styles.error} role="alert">
          {problem}
        </p>
      )}
      <div className={styles.actions}>
        {budget && (
          <Button variant="ghost" disabled={remove.isPending} onClick={() => setAsking(true)}>
            Remove budget
          </Button>
        )}
        <span className={styles.grow} />
        <Button variant="ghost" onClick={() => onDone(null)}>
          Cancel
        </Button>
        <Button type="submit" variant="primary" disabled={save.isPending}>
          {save.isPending ? 'Saving…' : 'Save budget'}
        </Button>
      </div>
      {asking && budget?.id && (
        <ConfirmDialog
          title="Remove this budget?"
          confirm="Remove budget"
          cancel="Keep it"
          onCancel={() => setAsking(false)}
          onConfirm={() => {
            setAsking(false);
            remove.mutate(budget.id!, {
              onSuccess: () => onDone('removed'),
              onError: () => setProblem('The budget couldn’t be removed. Try again.'),
            });
          }}
        >
          Its goal goes too. Your records stay as they are.
        </ConfirmDialog>
      )}
    </form>
  );
}
