import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { problemText } from '../photos/data';
import { libraryKeys, mergeExercise, useExerciseDuplicates, type Exercise } from './data';
import styles from './Library.module.css';

interface Plan {
  keep: Exercise;
  others: Exercise[];
}

/**
 * Merging exercises that are the same one (FR-TRN-02): the ones that look alike are offered with
 * a button to keep each, and any two can be merged by picking them. The others' sets, history and
 * records move to the one kept, their names become its aliases, and they're archived.
 */
export function ExerciseMerge({ exercises }: { exercises: Exercise[] }) {
  const client = useQueryClient();
  const duplicates = useExerciseDuplicates();
  const [plan, setPlan] = useState<Plan | null>(null);
  const [from, setFrom] = useState('');
  const [into, setInto] = useState('');
  const [picking, setPicking] = useState(false);
  const merge = useMutation({
    mutationFn: async ({ keep, others }: Plan) => {
      for (const other of others) await mergeExercise(other.id!, keep.id!);
    },
    onSuccess: () => {
      setPlan(null);
      setPicking(false);
      setFrom('');
      setInto('');
    },
    onSettled: () => client.invalidateQueries({ queryKey: libraryKeys.exercises }),
  });
  const byId = new Map(exercises.map((e) => [e.id!, e]));
  const groups = (duplicates.data ?? []).filter((g) => g.length > 1);
  const picked = from && into && from !== into ? { keep: byId.get(into), other: byId.get(from) } : null;
  return (
    <>
      {groups.map((group) => (
        <GlassCard key={group.map((e) => e.id).join()} className={styles.mergeCard}>
          <p className={styles.grow}>
            These look like the same exercise: <strong>{group.map((e) => e.name).join(' · ')}</strong>
          </p>
          {group.map((keep) => (
            <Button
              key={keep.id}
              onClick={() => setPlan({ keep, others: group.filter((e) => e.id !== keep.id) })}
            >
              Keep {keep.name}
            </Button>
          ))}
        </GlassCard>
      ))}
      {picking ? (
        <GlassCard className={styles.mergeCard}>
          <label className={styles.mergeField}>
            <span className="caption muted">Merge</span>
            <select className={styles.cellInput} value={from} onChange={(e) => setFrom(e.target.value)}>
              <option value="">Choose an exercise</option>
              {exercises.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.name}
                </option>
              ))}
            </select>
          </label>
          <label className={styles.mergeField}>
            <span className="caption muted">into</span>
            <select className={styles.cellInput} value={into} onChange={(e) => setInto(e.target.value)}>
              <option value="">Choose the one to keep</option>
              {exercises
                .filter((e) => e.id !== from)
                .map((e) => (
                  <option key={e.id} value={e.id}>
                    {e.name}
                  </option>
                ))}
            </select>
          </label>
          <Button
            disabled={!picked?.keep || !picked.other}
            onClick={() =>
              picked?.keep && picked.other && setPlan({ keep: picked.keep, others: [picked.other] })
            }
          >
            Merge…
          </Button>
          <Button variant="ghost" onClick={() => setPicking(false)}>
            Cancel
          </Button>
        </GlassCard>
      ) : (
        <div className={styles.toolbar}>
          <Button variant="ghost" onClick={() => setPicking(true)}>
            Merge two exercises…
          </Button>
        </div>
      )}
      {plan && (
        <ConfirmDialog
          title="Merge these exercises?"
          confirm={merge.isPending ? 'Merging…' : 'Merge'}
          cancel="Cancel"
          onConfirm={() => merge.mutate(plan)}
          onCancel={() => {
            setPlan(null);
            merge.reset();
          }}
        >
          <p>
            {plan.others.map((e) => e.name).join(', ')} becomes an alias of {plan.keep.name}. Its sets,
            history and records move there, and it’s archived.
          </p>
          {merge.isError && <p role="alert">{problemText(merge.error, 'They couldn’t be merged.')}</p>}
        </ConfirmDialog>
      )}
    </>
  );
}
