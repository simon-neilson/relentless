import { useEffect, type ReactNode } from 'react';
import styles from './Page.module.css';

interface Props {
  title: string;
  /** Beside the title: a day switcher, a breadcrumb. */
  context?: ReactNode;
  /** On the right of the top bar. */
  actions?: ReactNode;
  children: ReactNode;
}

/** A screen's top bar and content (WEB.md §3). Sets the document title too. */
export function Page({ title, context, actions, children }: Props) {
  useEffect(() => {
    document.title = `${title} · Relentless`;
  }, [title]);
  return (
    <div className={styles.page}>
      <header className={styles.top}>
        <h1>{title}</h1>
        {context && <div className={styles.context}>{context}</div>}
        {actions && <div className={styles.actions}>{actions}</div>}
      </header>
      <div className={styles.content}>{children}</div>
    </div>
  );
}
