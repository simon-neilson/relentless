import {
  useCallback,
  useEffect,
  useEffectEvent,
  useRef,
  useState,
  type DragEvent,
  type MouseEvent,
} from 'react';
import { Link, useSearchParams } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { ImagePlus, PanelRight } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { usePanel } from '../../shell/panel';
import { PhotoDetails } from './PhotoDetails';
import { useIsDemo } from '../../auth/demo';
import { AddPhotos, type Batch } from './AddPhotos';
import { filesFromDrop, onlyImages } from './clean';
import {
  defaultPair,
  POSES,
  poseLabel,
  photoKeys,
  step,
  useConsent,
  usePhotos,
  usePhotoUrl,
  type BodyPhoto,
  type Pose,
} from './data';
import styles from './BodyPhotos.module.css';

const longDay = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });
const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const year = new Intl.DateTimeFormat('en-AU', { year: 'numeric' });

const dayOf = (iso: string | undefined) => (iso ? new Date(`${iso}T00:00:00`) : null);

function timeText(time: string | null | undefined): string {
  if (!time) return '';
  const [h, m] = time.split(':').map(Number);
  const hour = h! % 12 || 12;
  return `${hour}:${String(m).padStart(2, '0')} ${h! < 12 ? 'am' : 'pm'}`;
}

/**
 * Body photos (WEB.md §4 "Body photos compare", FR-PHOTO-07, FR-PHOTO-11, FR-PHOTO-12): two photos of
 * a pose side by side at full height or overlaid with a slider, a strip of every photo of the pose,
 * the analysis in the panel, and photos added by dropping them, or a folder of them, anywhere here.
 */
export default function BodyPhotosPage() {
  const [params, setParams] = useSearchParams();
  const pose = (POSES.find((p) => p.value === params.get('pose'))?.value ?? 'FRONT') satisfies Pose;
  const overlay = params.get('view') === 'overlay';
  const consent = useConsent();
  const photos = usePhotos();
  const ofPose = (photos.data ?? []).filter((p) => p.pose === pose && !p.deleted && !p.purged);
  const [firstId, lastId] = defaultPair(ofPose);
  const left = ofPose.find((p) => p.id === params.get('a'))?.id ?? firstId;
  const right = ofPose.find((p) => p.id === params.get('b'))?.id ?? lastId;
  const leftPhoto = ofPose.find((p) => p.id === left);
  const rightPhoto = ofPose.find((p) => p.id === right);
  const panel = usePanel();
  const [batch, setBatch] = useState<Batch | null>(null);
  const [dragging, setDragging] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);
  const client = useQueryClient();
  // A demo account takes in no photos (FR-ACC-12).
  const demo = useIsDemo();
  const canAdd = consent.data?.current === true && !demo;

  const update = useCallback(
    (change: (next: URLSearchParams) => void) => {
      const next = new URLSearchParams(params);
      change(next);
      setParams(next, { replace: true });
    },
    [params, setParams],
  );

  // The analysis of the chosen pair goes in the panel, beside the photos.
  const { showDetails, clearDetails } = panel;
  const pairKey = leftPhoto && rightPhoto && left !== right ? `photos:${left}:${right}` : null;
  const showPair = () => {
    if (!pairKey || !leftPhoto || !rightPhoto) return;
    const [earlier, later] =
      ofPose.indexOf(leftPhoto) <= ofPose.indexOf(rightPhoto)
        ? [leftPhoto, rightPhoto]
        : [rightPhoto, leftPhoto];
    showDetails({
      key: pairKey,
      label: `Analysis · ${poseLabel(pose)}, ${shortDay.format(dayOf(earlier.occurredOn)!)} to ${shortDay.format(dayOf(later.occurredOn)!)}`,
      content: <PhotoDetails earlier={earlier} later={later} />,
    });
  };
  // Only when the pair changes; the details read their own data.
  const onPairChange = useEffectEvent(showPair);
  useEffect(() => onPairChange(), [pairKey]);
  // Leaving takes the analysis out of the panel. The panel's functions change as it does, so the
  // latest is kept in a ref and only leaving calls it.
  const clearRef = useRef(() => {});
  useEffect(() => {
    clearRef.current = () => clearDetails(pairKey ?? undefined);
  }, [clearDetails, pairKey]);
  useEffect(() => () => clearRef.current(), []);

  // ← and → step the right-hand photo through the strip.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement;
      if (target.closest('input, textarea, select, [role="slider"], [role="radiogroup"]')) return;
      if (event.metaKey || event.ctrlKey || event.altKey) return;
      if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
      const next = step(ofPose, right, event.key === 'ArrowRight' ? 1 : -1);
      if (next && next !== right) {
        event.preventDefault();
        update((p) => p.set('b', next));
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [ofPose, right, update]);

  const start = (files: File[]) => {
    if (!files.length) return;
    setBatch({ files, startedAt: Date.now() });
  };
  const onDrop = async (event: DragEvent) => {
    event.preventDefault();
    setDragging(false);
    if (!canAdd || batch?.running) return;
    start(await filesFromDrop(event.dataTransfer.items));
  };
  const finished = () => void client.invalidateQueries({ queryKey: photoKeys.list });

  const pick = (photo: BodyPhoto, event: MouseEvent) => {
    update((p) => {
      p.set(event.shiftKey ? 'b' : 'a', photo.id!);
      if (!event.shiftKey && !p.get('b') && right) p.set('b', right);
    });
  };

  return (
    <Page
      title="Body photos"
      context={
        <nav aria-label="Breadcrumb" className={styles.crumbs}>
          <Link to="/trends">Trends</Link> · Body photos
        </nav>
      }
    >
      <div
        className={`${styles.page} ${dragging ? styles.dragging : ''}`}
        onDragOver={(event) => {
          if (!canAdd || !event.dataTransfer.types.includes('Files')) return;
          event.preventDefault();
          setDragging(true);
        }}
        onDragLeave={(event) => {
          if (event.currentTarget === event.target) setDragging(false);
        }}
        onDrop={(event) => void onDrop(event)}
      >
        <div className={styles.toolbar}>
          <Segmented
            label="Pose"
            segments={POSES}
            value={pose}
            onChange={(value) =>
              update((p) => {
                p.set('pose', value);
                p.delete('a');
                p.delete('b');
              })
            }
          />
          <Segmented
            label="View"
            segments={[
              { value: 'side', label: 'Side by side' },
              { value: 'overlay', label: 'Overlay' },
            ]}
            value={overlay ? 'overlay' : 'side'}
            onChange={(value) =>
              update((p) => (value === 'overlay' ? p.set('view', 'overlay') : p.delete('view')))
            }
          />
          <span className={styles.spacer} />
          {pairKey && !panel.open && (
            <Button variant="ghost" icon={<PanelRight aria-hidden />} onClick={showPair}>
              Analysis
            </Button>
          )}
          {canAdd && (
            <>
              <Button
                icon={<ImagePlus aria-hidden />}
                disabled={batch?.running}
                onClick={() => fileInput.current?.click()}
              >
                Add photos
              </Button>
              <input
                ref={fileInput}
                type="file"
                accept="image/jpeg,image/png"
                multiple
                hidden
                onChange={(event) => {
                  start(onlyImages([...(event.target.files ?? [])]));
                  event.target.value = '';
                }}
              />
            </>
          )}
        </div>

        {batch && (
          <AddPhotos
            key={batch.startedAt}
            batch={batch}
            onRunning={(running) => setBatch((b) => (b ? { ...b, running } : b))}
            onFinished={finished}
            onClose={() => setBatch(null)}
          />
        )}

        {consent.data && !consent.data.current && (
          <GlassCard className={styles.notice}>
            <h2 className={styles.noticeTitle}>Body photos start on the phone</h2>
            <p className="muted">
              Take your first one in the app, where you agree to how they’re kept: only your body’s outline
              and shape, in grey, with no face or background. Then they’re here to compare, and you can add
              more from this computer.
            </p>
          </GlassCard>
        )}
        {photos.isPending && <p className="muted">Loading your photos…</p>}
        {photos.isError && <p className="muted">Your photos couldn’t load.</p>}
        {photos.isSuccess && ofPose.length === 0 && consent.data?.current && (
          <GlassCard className={styles.notice}>
            <p className="muted">
              No {poseLabel(pose).toLowerCase()} photos yet. Drop photos or a folder of them here, or use Add
              photos.
            </p>
          </GlassCard>
        )}

        {leftPhoto &&
          (overlay && rightPhoto ? (
            <Overlay left={leftPhoto} right={rightPhoto} />
          ) : (
            <div className={styles.pair}>
              <Frame photo={leftPhoto} side="Left" />
              {rightPhoto && rightPhoto !== leftPhoto ? (
                <Frame photo={rightPhoto} side="Right" />
              ) : (
                <GlassCard className={`${styles.frame} ${styles.empty}`}>
                  <p className="muted">Shift-click a photo in the strip to compare it with this one.</p>
                </GlassCard>
              )}
            </div>
          ))}

        {ofPose.length > 0 && (
          <GlassCard className={styles.stripCard}>
            <ul className={styles.strip} aria-label={`Every ${poseLabel(pose).toLowerCase()} photo`}>
              {ofPose.map((photo) => (
                <li key={photo.id}>
                  <Thumb
                    photo={photo}
                    side={photo.id === left ? 'Left' : photo.id === right ? 'Right' : null}
                    onPick={(event) => pick(photo, event)}
                  />
                </li>
              ))}
            </ul>
            <p className="caption muted">
              Click a photo for the left, shift-click for the right. ← and → step the right.
            </p>
          </GlassCard>
        )}
        {dragging && (
          <div className={styles.dropHint} aria-hidden>
            Drop photos or a folder to add them
          </div>
        )}
      </div>
    </Page>
  );
}

function Frame({ photo, side }: { photo: BodyPhoto; side: 'Left' | 'Right' }) {
  const url = usePhotoUrl(photo.id);
  const day = dayOf(photo.occurredOn);
  const label = `${poseLabel(photo.pose)} body photo, ${day ? longDay.format(day) : ''}`;
  return (
    <GlassCard className={styles.frame}>
      <header className={styles.frameHead}>
        <strong>{day ? longDay.format(day) : ''}</strong>
        <span className="muted">
          {[poseLabel(photo.pose), timeText(photo.time)].filter(Boolean).join(' · ')}
          {day && day.getFullYear() !== new Date().getFullYear() ? ` · ${year.format(day)}` : ''}
        </span>
        <span className={styles.side}>{side}</span>
      </header>
      <div className={styles.canvas}>
        {url ? <img src={url} alt={label} draggable={false} /> : <span className="muted">Loading…</span>}
      </div>
      {photo.note && <p className="caption muted">{photo.note}</p>}
    </GlassCard>
  );
}

/** Both photos in one frame: the left tinted accent.light, the right in grey, mixed by a slider. */
function Overlay({ left, right }: { left: BodyPhoto; right: BodyPhoto }) {
  const [mix, setMix] = useState(50);
  const leftUrl = usePhotoUrl(left.id);
  const rightUrl = usePhotoUrl(right.id);
  const leftDay = dayOf(left.occurredOn);
  const rightDay = dayOf(right.occurredOn);
  return (
    <GlassCard className={`${styles.frame} ${styles.overlayFrame}`}>
      <div
        className={styles.canvas}
        role="img"
        aria-label={`${poseLabel(left.pose)} photos of ${leftDay ? longDay.format(leftDay) : ''} and ${rightDay ? longDay.format(rightDay) : ''}, overlaid`}
      >
        {leftUrl && (
          <span
            className={styles.tinted}
            style={{
              maskImage: `url(${leftUrl})`,
              WebkitMaskImage: `url(${leftUrl})`,
              opacity: 1 - mix / 100,
            }}
          />
        )}
        {rightUrl && <img src={rightUrl} alt="" draggable={false} style={{ opacity: mix / 100 }} />}
      </div>
      <div className={styles.mix}>
        <span className={styles.leftDay}>{leftDay ? longDay.format(leftDay) : ''}</span>
        <input
          type="range"
          min={0}
          max={100}
          value={mix}
          aria-label="Mix between the two photos"
          aria-valuetext={`${100 - mix} % ${leftDay ? shortDay.format(leftDay) : ''}, ${mix} % ${rightDay ? shortDay.format(rightDay) : ''}`}
          onChange={(event) => setMix(Number(event.target.value))}
        />
        <span>{rightDay ? longDay.format(rightDay) : ''}</span>
      </div>
    </GlassCard>
  );
}

function Thumb({
  photo,
  side,
  onPick,
}: {
  photo: BodyPhoto;
  side: 'Left' | 'Right' | null;
  onPick: (event: MouseEvent) => void;
}) {
  const url = usePhotoUrl(photo.id);
  const day = dayOf(photo.occurredOn);
  return (
    <button
      type="button"
      className={styles.thumb}
      aria-pressed={side != null}
      aria-label={`${day ? longDay.format(day) : ''}${side ? `, on the ${side.toLowerCase()}` : ''}`}
      onClick={onPick}
    >
      <span className={styles.thumbImage}>{url && <img src={url} alt="" draggable={false} />}</span>
      <span className={styles.thumbDay}>{day ? shortDay.format(day) : ''}</span>
    </button>
  );
}
