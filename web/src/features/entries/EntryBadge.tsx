import type { Entry } from '../../api/types';
import { classOf, CLASS_LABEL, kindOf } from './entryClass';
import styles from './EntryBadge.module.css';

/** An entry's class and kind at a glance (DESIGN.md §6 `EntryKindChip`). */
export function EntryBadge({ entry, size = 34 }: { entry: Entry; size?: number }) {
  const entryClass = classOf(entry);
  const kind = kindOf(entry);
  const Icon = kind.icon;
  return (
    <span
      className={`${styles.badge} ${styles[entryClass]}`}
      style={{ width: size, height: size }}
      role="img"
      aria-label={`${CLASS_LABEL[entryClass]}, ${kind.name}`}
    >
      <Icon aria-hidden />
    </span>
  );
}
