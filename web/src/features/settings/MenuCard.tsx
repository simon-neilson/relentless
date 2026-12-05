import { Link } from 'react-router';
import { setMenuChoice, useMenuChoice } from '../../shell/menuChoices';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { useMoneySettings, useTurnMoneyOn } from '../money/data';
import styles from './Settings.module.css';

/**
 * In the menu: what the sidebar lists beyond the everyday places. Imports is left out until it's
 * chosen here (it still opens from Workout's Import from another app), and Money is listed once
 * it's turned on (FR-MON-01).
 */
export function MenuCard() {
  const imports = useMenuChoice('imports');
  const money = useMoneySettings();
  const turnOn = useTurnMoneyOn();
  const moneyOn = money.data?.enabled === true;
  return (
    <GlassCard className={styles.card} aria-labelledby="menu-title">
      <h3 id="menu-title" className={styles.cardTitle}>
        In the menu
      </h3>
      <ul className={styles.rows}>
        <li className={styles.row}>
          <div className={styles.rowText}>
            <span className={styles.rowLabel} id="menu-imports">
              Imports
            </span>
            <span className="caption muted">Bring in history from a file or another app.</span>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={imports}
            aria-labelledby="menu-imports"
            className={styles.switch}
            onClick={() => setMenuChoice('imports', !imports)}
          >
            <span className={styles.knob} />
          </button>
        </li>
        {/* Money is only offered where it's switched on for the account (a 404 means it isn't). */}
        {money.data && (
          <li className={styles.row}>
            <div className={styles.rowText}>
              <span className={styles.rowLabel}>Money</span>
              <span className="caption muted">
                {moneyOn
                  ? 'On, so it’s in the menu.'
                  : 'Spending, budgets and saving goals. Off until you turn it on.'}
              </span>
            </div>
            {moneyOn ? (
              <Link to="/you/money">Open Money</Link>
            ) : (
              <Button disabled={turnOn.isPending} onClick={() => turnOn.mutate()}>
                {turnOn.isPending ? 'Turning on…' : 'Turn on Money'}
              </Button>
            )}
          </li>
        )}
      </ul>
      {turnOn.isError && <p className="caption muted">Money couldn’t be turned on. Try again.</p>}
    </GlassCard>
  );
}
