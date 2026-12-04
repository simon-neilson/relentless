import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { RotateCcw } from 'lucide-react';
import { api } from '../../api/client';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { libraryKeys } from '../library/data';
import styles from './SetEditor.module.css';
import { symbol, unitOf, useGymUnit, type WeightUnit } from './units';

type Choice = 'DEFAULT' | WeightUnit;

interface Props {
  exerciseId: string;
  exerciseName: string;
  /** The unit its weights are in now: its own, else the gym default. */
  unit: WeightUnit;
  /** Its own unit, or null when it follows the gym default. */
  own: WeightUnit | null;
  /** How many of its sets were typed in each unit, to ask about earlier sets. */
  setsIn: { KG: number; LB: number };
}

interface Asking {
  from: WeightUnit;
  to: WeightUnit;
  count: number;
}

interface Done {
  message: string;
  undo?: () => Promise<void>;
}

/**
 * Which unit an exercise's weights are in (FR-TRN-49, D63): the gym default, kg or lb. When the
 * unit changes and earlier sets were typed in the old one, it asks whether they were really in the
 * new one too. "They were kg" leaves them; the other relabels them, with Undo. Nothing is converted.
 */
export function WeightUnitChoice({ exerciseId, exerciseName, unit, own, setsIn }: Props) {
  const client = useQueryClient();
  const gym = useGymUnit();
  const [asking, setAsking] = useState<Asking | null>(null);
  const [done, setDone] = useState<Done | null>(null);
  const [busy, setBusy] = useState(false);
  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ['train'] }),
      client.invalidateQueries({ queryKey: libraryKeys.exercises }),
    ]);
  };
  const now = (to: WeightUnit) => `${exerciseName} is now in ${symbol(to)}.`;

  async function choose(choice: Choice) {
    if (choice === (own ?? 'DEFAULT')) return;
    setBusy(true);
    setDone(null);
    try {
      const { data: saved, response } = await api.PATCH('/api/v1/exercises/{id}', {
        params: { path: { id: exerciseId } },
        body: { weightUnit: choice },
      });
      if (!response.ok) throw new Error(String(response.status));
      const to = unitOf(saved?.weightUnit ?? (choice === 'DEFAULT' ? gym : choice));
      const count = setsIn[unit];
      if (to !== unit && count > 0) setAsking({ from: unit, to, count });
      else setDone({ message: now(to) });
      await refresh();
    } catch {
      setDone({ message: 'That couldn’t be saved. Try again.' });
    } finally {
      setBusy(false);
    }
  }

  async function relabel({ from, to }: Asking) {
    setAsking(null);
    try {
      const { data: result, response } = await api.POST('/api/v1/exercises/{id}/relabel-sets', {
        params: { path: { id: exerciseId } },
        body: { unit: to },
      });
      if (!response.ok) throw new Error(String(response.status));
      const ids = result?.setIds ?? [];
      await refresh();
      setDone({
        message: `${ids.length} set${ids.length === 1 ? ' now reads' : 's now read'} ${symbol(to)}.`,
        undo: ids.length
          ? async () => {
              const { response: back } = await api.POST('/api/v1/exercises/{id}/relabel-sets', {
                params: { path: { id: exerciseId } },
                body: { unit: from, setIds: ids },
              });
              if (!back.ok) throw new Error(String(back.status));
            }
          : undefined,
      });
    } catch {
      setDone({ message: 'Those sets couldn’t be changed. Try again.' });
    }
  }

  return (
    <>
      <label className={styles.unitChoice}>
        <span className="caption muted">Weights in</span>
        <select
          className={styles.unitSelect}
          aria-label="Weights in"
          value={own ?? 'DEFAULT'}
          disabled={busy}
          onChange={(e) => void choose(e.target.value as Choice)}
        >
          <option value="DEFAULT">Your default ({symbol(gym)})</option>
          <option value="KG">kg</option>
          <option value="LB">lb</option>
        </select>
      </label>
      {asking && (
        <ConfirmDialog
          title="Your earlier sets"
          confirm={`They were ${symbol(asking.to)} too`}
          cancel={`They were ${symbol(asking.from)}`}
          onConfirm={() => void relabel(asking)}
          onCancel={() => {
            setDone({ message: now(asking.to) });
            setAsking(null);
          }}
        >
          <p>
            {asking.count === 1
              ? `1 earlier set of ${exerciseName} is logged in ${symbol(asking.from)}.`
              : `${asking.count} earlier sets of ${exerciseName} are logged in ${symbol(asking.from)}.`}{' '}
            Were they really {symbol(asking.from)}? Each set keeps the number it was typed with.
          </p>
        </ConfirmDialog>
      )}
      {done && (
        <div className={styles.undoBar} role="status">
          <span>{done.message}</span>
          {done.undo && (
            <Button
              variant="ghost"
              icon={<RotateCcw aria-hidden size={16} />}
              onClick={async () => {
                try {
                  await done.undo!();
                  setDone(null);
                  await refresh();
                } catch {
                  setDone({ message: 'That couldn’t be undone. Try again.', undo: done.undo });
                }
              }}
            >
              Undo
            </Button>
          )}
          <Button variant="ghost" onClick={() => setDone(null)}>
            Dismiss
          </Button>
        </div>
      )}
    </>
  );
}
