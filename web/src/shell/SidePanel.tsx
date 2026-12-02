import { lazy, Suspense, useCallback, useEffect, useRef, useState, type CSSProperties } from 'react';
import { X } from 'lucide-react';
import { readPref, writePref } from '../lib/prefs';
import { IconButton } from '../ui/IconButton';
import { Segmented } from '../ui/Segmented';
import { usePanel, type PanelTab } from './panel';
import styles from './SidePanel.module.css';

const CoachPanel = lazy(() => import('../features/coach/CoachPanel'));

const WIDTH_PREF = 'panel.width';
const MIN_WIDTH = 320;
const MAX_WIDTH = 560;

/**
 * The side panel (WEB.md §3, FR-WEB-07): the coach and details beside the work on a wide screen,
 * over it on a narrow one. Its width is dragged between 320 and 560 px and remembered.
 */
export function SidePanel() {
  const panel = usePanel();
  const [width, setWidth] = useState(() => clamp(readPref(WIDTH_PREF, 400)));
  const dragging = useRef(false);

  const onPointerMove = useCallback((event: PointerEvent) => {
    if (!dragging.current) return;
    setWidth(clamp(window.innerWidth - event.clientX));
  }, []);

  useEffect(() => {
    const stop = () => {
      if (!dragging.current) return;
      dragging.current = false;
      document.body.style.removeProperty('user-select');
      setWidth((current) => {
        writePref(WIDTH_PREF, current);
        return current;
      });
    };
    window.addEventListener('pointermove', onPointerMove);
    window.addEventListener('pointerup', stop);
    return () => {
      window.removeEventListener('pointermove', onPointerMove);
      window.removeEventListener('pointerup', stop);
    };
  }, [onPointerMove]);

  if (!panel.open) return null;

  const tabs: { value: PanelTab; label: string }[] = [
    { value: 'coach', label: 'Coach' },
    { value: 'details', label: 'Details' },
  ];

  return (
    <>
      <div className={styles.scrim} onClick={panel.close} aria-hidden />
      <aside
        className={styles.panel}
        style={{ '--panel-width': `${width}px` } as CSSProperties}
        aria-label="Side panel"
      >
        <div
          className={styles.handle}
          role="separator"
          aria-orientation="vertical"
          aria-label="Panel width"
          aria-valuemin={MIN_WIDTH}
          aria-valuemax={MAX_WIDTH}
          aria-valuenow={width}
          tabIndex={0}
          onPointerDown={(event) => {
            dragging.current = true;
            document.body.style.userSelect = 'none';
            event.preventDefault();
          }}
          onKeyDown={(event) => {
            const step = event.key === 'ArrowLeft' ? 20 : event.key === 'ArrowRight' ? -20 : 0;
            if (!step) return;
            event.preventDefault();
            const next = clamp(width + step);
            setWidth(next);
            writePref(WIDTH_PREF, next);
          }}
        />
        <header className={styles.top}>
          <Segmented label="Panel" segments={tabs} value={panel.tab} onChange={panel.setTab} />
          <IconButton label="Close the panel (Esc)" onClick={panel.close}>
            <X aria-hidden />
          </IconButton>
        </header>
        <div className={styles.body}>
          {/* Both stay mounted, so a coach answer keeps streaming while Details shows. */}
          <div hidden={panel.tab !== 'coach'} className={styles.tab}>
            <Suspense fallback={null}>
              <CoachPanel />
            </Suspense>
          </div>
          <div hidden={panel.tab !== 'details'} className={styles.tab}>
            {panel.details ? (
              <section aria-label={panel.details.label} className={styles.details}>
                {panel.details.content}
              </section>
            ) : (
              <p className={`muted ${styles.empty}`}>Pick an entry on Today to see it here.</p>
            )}
          </div>
        </div>
      </aside>
    </>
  );
}

function clamp(width: number): number {
  return Math.min(MAX_WIDTH, Math.max(MIN_WIDTH, Math.round(width)));
}
