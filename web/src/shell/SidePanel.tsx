import { useCallback, useEffect, useRef, useState, type CSSProperties } from 'react';
import { useLocation } from 'react-router';
import { X } from 'lucide-react';
import { readPref, writePref } from '../lib/prefs';
import { IconButton } from '../ui/IconButton';
import { usePanel } from './panel';
import styles from './SidePanel.module.css';

const WIDTH_PREF = 'panel.width';
const MIN_WIDTH = 320;
const MAX_WIDTH = 560;

/**
 * The details panel (WEB.md §3, FR-WEB-07, D77): what's picked on the page, beside it on a wide
 * screen, over it on a narrow one and a sheet on a phone. No tabs and no button of its own: it's
 * there while something is picked and gone otherwise. Its width is dragged between 320 and 560 px
 * and remembered.
 */
export function SidePanel() {
  const panel = usePanel();
  const { pathname } = useLocation();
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

  const details = panel.details;
  // Picked on another page: leaving it closes the panel (the shell clears it as the page changes).
  if (!details || details.path !== pathname) return null;

  return (
    <>
      <div className={styles.scrim} onClick={panel.close} aria-hidden />
      <aside
        className={styles.panel}
        style={{ '--panel-width': `${width}px` } as CSSProperties}
        aria-label="Details"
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
          <h2 className={styles.title}>{details.label}</h2>
          <IconButton label="Close (Esc)" onClick={panel.close}>
            <X aria-hidden />
          </IconButton>
        </header>
        <section key={details.key} aria-label={details.label} className={styles.details}>
          {details.content}
        </section>
      </aside>
    </>
  );
}

function clamp(width: number): number {
  return Math.min(MAX_WIDTH, Math.max(MIN_WIDTH, Math.round(width)));
}
