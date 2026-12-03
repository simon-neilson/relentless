import { useEffect, useId, useRef, useState } from 'react';
import type { WeekRecap } from '../../api/types';
import { Button } from '../../ui/Button';
import dialogStyles from '../../ui/ConfirmDialog.module.css';
import { drawShareImage, shareContent, SHARE_SIZE, type ShareWhich } from './share';
import styles from './Recap.module.css';

interface Props {
  recap: WeekRecap;
  which: ShareWhich;
  onClose: () => void;
}

/**
 * Save a card as an image (FR-COACH-12): a preview with Hide names, on by default, then a download.
 * The image is drawn in the browser; nothing is sent to Relentless.
 */
export function ShareDialog({ recap, which, onClose }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const id = useId();
  const [hideNames, setHideNames] = useState(true);
  const [failed, setFailed] = useState(false);
  const content = shareContent(recap, which, hideNames);

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);

  useEffect(() => {
    if (canvas.current) drawShareImage(canvas.current, content);
  });

  const save = () => {
    const c = canvas.current;
    if (!c || !drawShareImage(c, content) || typeof c.toBlob !== 'function') {
      setFailed(true);
      return;
    }
    c.toBlob((blob) => {
      if (!blob) {
        setFailed(true);
        return;
      }
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `your-week-${recap.weekStart ?? ''}.png`;
      link.click();
      URL.revokeObjectURL(url);
      onClose();
    }, 'image/png');
  };

  return (
    <dialog
      ref={ref}
      className={dialogStyles.dialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
    >
      <h2 id={`${id}-title`} className={dialogStyles.title}>
        Share this card
      </h2>
      <div className={dialogStyles.body}>
        <canvas
          ref={canvas}
          className={styles.shareCanvas}
          width={SHARE_SIZE.width}
          height={SHARE_SIZE.height}
          role="img"
          aria-label={[content.label, content.hero, content.sub, ...content.lines].filter(Boolean).join('. ')}
        />
        <label className={styles.shareToggle}>
          <input type="checkbox" checked={hideNames} onChange={(e) => setHideNames(e.target.checked)} />
          <span>
            Hide names
            <br />
            <span className="muted caption">
              Goals and session kinds show as what they are, such as Weekly goal
            </span>
          </span>
        </label>
        {failed && <p className="muted">The image couldn’t be made just now.</p>}
        <p className="muted caption">
          The image is made in your browser. Nothing is sent to Relentless, and nothing is shared unless you
          choose to.
        </p>
      </div>
      <div className={dialogStyles.actions}>
        <Button variant="ghost" onClick={onClose}>
          Cancel
        </Button>
        <Button variant="primary" onClick={save}>
          Save image
        </Button>
      </div>
    </dialog>
  );
}
