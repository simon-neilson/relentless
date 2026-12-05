import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type DragEvent,
  type FormEvent,
  type KeyboardEvent,
} from 'react';
import { Link, useLocation } from 'react-router';
import {
  Activity,
  ArrowUp,
  Check,
  FileClock,
  ImagePlus,
  Star,
  Undo2,
  UtensilsCrossed,
  X,
} from 'lucide-react';
import { isoDate, today as todayOf } from '../../lib/dates';
import { usePanel } from '../../shell/panel';
import { Button } from '../../ui/Button';
import { IconButton } from '../../ui/IconButton';
import { Segmented } from '../../ui/Segmented';
import { AlertCard } from '../coach/CoachPanel';
import { CoachMarkdown } from '../coach/CoachMarkdown';
import { screenOf, type ChatItem } from './chat';
import {
  asksFirst,
  isPhoto,
  MAX_PHOTOS,
  serveInWords,
  useFavourites,
  type Favourite,
  type FoodAmount,
} from './data';
import { QuestionCard } from './QuestionCard';
import { useLogChat, waitingFrom, type LogChat } from './useLogChat';
import styles from './Log.module.css';

/**
 * Log in the side panel (WEB.md §1, §3, SPEC §4.16): type what you ate, drank or did as you'd
 * say it, drop photos of a meal or a label, or click a favourite. The day's chat is the phone's
 * too, so what was logged there shows here. Nothing is kept in the browser (FR-WEB-11).
 */
export default function LogPanel() {
  const location = useLocation();
  const where = useRef({ pathname: location.pathname, search: location.search });
  useEffect(() => {
    where.current = { pathname: location.pathname, search: location.search };
  }, [location.pathname, location.search]);
  const day = useCallback(() => {
    const today = isoDate(todayOf());
    const screen = screenOf(where.current.pathname, where.current.search, today);
    return { screen, date: screen.date ?? today };
  }, []);
  const chat = useLogChat(day);
  const [photos, setPhotos] = useState<File[]>([]);
  const [dragging, setDragging] = useState(false);
  const [note, setNote] = useState<string | null>(null);

  const addPhotos = (files: File[]) => {
    const usable = files.filter(isPhoto);
    const room = MAX_PHOTOS - photos.length;
    if (usable.length < files.length) setNote('Only JPEG and PNG photos can be sent.');
    else if (usable.length > room) setNote(`Up to ${MAX_PHOTOS} photos at a time.`);
    else setNote(null);
    if (usable.length && room > 0) setPhotos((all) => [...all, ...usable.slice(0, room)]);
  };

  const onDrop = (event: DragEvent) => {
    event.preventDefault();
    setDragging(false);
    addPhotos(Array.from(event.dataTransfer.files));
  };

  return (
    <div
      className={`${styles.panel} ${dragging ? styles.dragging : ''}`}
      onDragOver={(event) => {
        if (!event.dataTransfer.types.includes('Files')) return;
        event.preventDefault();
        setDragging(true);
      }}
      onDragLeave={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setDragging(false);
      }}
      onDrop={onDrop}
    >
      <Chat chat={chat} />
      {chat.side && <SideBanner chat={chat} />}
      <Favourites chat={chat} />
      <Composer
        chat={chat}
        photos={photos}
        note={note}
        onPhotos={addPhotos}
        onRemovePhoto={(index) => setPhotos((all) => all.filter((_, i) => i !== index))}
        onSent={() => {
          setPhotos([]);
          setNote(null);
        }}
      />
      {dragging && (
        <div className={styles.dropHint} aria-hidden>
          <ImagePlus />
          <p>Drop photos of a meal or a label</p>
        </div>
      )}
    </div>
  );
}

function Chat({ chat }: { chat: LogChat }) {
  const end = useRef<HTMLDivElement>(null);
  const count = chat.items.length;
  const replying = chat.reply?.text.length ?? -1;
  const waiting = waitingFrom(chat.items);
  useEffect(() => {
    end.current?.scrollIntoView?.({ block: 'end' });
  }, [count, replying]);

  return (
    <div className={styles.scroll} aria-live="polite" aria-busy={chat.sending}>
      {chat.state === 'loading' && <p className="muted">Opening today’s log…</p>}
      {chat.state === 'failed' && (
        <div className={styles.loadFailed}>
          <p className="muted">Couldn’t open today’s log.</p>
          <Button onClick={() => void chat.open()}>Try again</Button>
        </div>
      )}
      {chat.state === 'ready' && count === 0 && (
        <p className="muted">
          Log a meal, a drink, a workout or a weigh-in, as you’d say it: “two flat whites this morning”, “ran
          5 km at lunch”. Drop in a photo of a meal or a label, or click a favourite.
        </p>
      )}
      {chat.items.slice(0, waiting).map((item) => (
        <Item key={item.key} item={item} chat={chat} />
      ))}
      {/* The reply being written sits under its own message, above what waits its turn. */}
      {chat.reply && (
        <div className={styles.coach}>
          {chat.reply.text ? (
            <CoachMarkdown source={chat.reply.text} />
          ) : (
            <p className={`muted ${styles.thinking}`}>
              {chat.reply.status === 'escalated' ? 'Thinking harder about this…' : 'Working on it…'}
            </p>
          )}
        </div>
      )}
      {chat.items.slice(waiting).map((item) => (
        <Item key={item.key} item={item} chat={chat} />
      ))}
      <div ref={end} />
    </div>
  );
}

function Item({ item, chat }: { item: ChatItem; chat: LogChat }) {
  const panel = usePanel();
  switch (item.kind) {
    case 'said':
      return (
        <div className={styles.mine}>
          <p className={`${styles.bubble} ${item.failed ? styles.failedBubble : ''}`}>{item.text}</p>
          {item.waiting && <p className={styles.waiting}>Goes next</p>}
          {item.failed && (
            <div className={styles.failed}>
              <span>{item.failed === 'No reply' ? 'This got no reply.' : item.failed}</span>
              {item.canRetry !== false && (
                <button type="button" disabled={!chat.canSend} onClick={() => void chat.retry(item)}>
                  Try again
                </button>
              )}
              <button type="button" onClick={() => chat.remove(item)}>
                Remove
              </button>
            </div>
          )}
        </div>
      );
    case 'photos':
      return (
        <div className={styles.mine}>
          <div className={styles.sentPhotos}>
            {item.urls.map((url, index) => (
              <img key={url} src={url} alt={`Photo ${index + 1} sent`} />
            ))}
          </div>
          {item.text && <p className={styles.bubble}>{item.text}</p>}
          {item.failed && (
            <div className={styles.failed}>
              <span>{item.failed}</span>
              <button type="button" onClick={() => chat.remove(item)}>
                Remove
              </button>
            </div>
          )}
        </div>
      );
    case 'coach':
      return (
        <div className={styles.coach}>
          <CoachMarkdown source={item.text} />
        </div>
      );
    case 'applied':
      return (
        <div className={`${styles.applied} ${item.undone ? styles.undone : ''}`}>
          <Check aria-hidden />
          <p>{item.applied.summary}</p>
          {item.undone ? (
            <span className="muted caption">Undone</span>
          ) : (
            item.applied.changesetId && (
              <Button icon={<Undo2 aria-hidden />} onClick={() => void chat.undo(item)}>
                Undo
              </Button>
            )
          )}
        </div>
      );
    case 'draft':
      return (
        <div className={styles.applied}>
          <FileClock aria-hidden />
          <p>{item.summary || 'A draft is ready to review.'}</p>
          <Link className={styles.link} to={`/you/imports/drafts/${encodeURIComponent(item.draftId)}`}>
            Review it
          </Link>
        </div>
      );
    case 'question':
      return (
        <QuestionCard
          question={item.question}
          answered={item.answered}
          disabled={chat.sending}
          onAnswer={(answer, shown) => void chat.answer(item, answer, shown)}
        />
      );
    case 'notice':
      switch (item.tone) {
        case 'error':
          return (
            <p className={styles.error} role="alert">
              {item.text || 'That didn’t work. Try again.'}
            </p>
          );
        case 'ask':
          return (
            <div className={styles.notice}>
              <p className="muted">That’s a question for your coach.</p>
              {item.text && <Button onClick={() => panel.askCoach(item.text!)}>Ask your coach</Button>}
            </div>
          );
        case 'backfill':
          return (
            <p className={`muted ${styles.noticeLine}`}>
              Filling in past days. What you say next goes into a draft you review before it’s saved.
            </p>
          );
        default:
          return <p className={`muted ${styles.noticeLine}`}>Handed on to another of your coach’s tasks.</p>;
      }
    case 'alert':
      return <AlertCard alert={item.alert} />;
  }
}

function SideBanner({ chat }: { chat: LogChat }) {
  const photo = chat.side?.task === 'photo';
  return (
    <div className={styles.side}>
      <p>{photo ? 'Answering about your photos' : 'Filling in past days'}</p>
      <button type="button" onClick={chat.endSide}>
        Back to the log
      </button>
    </div>
  );
}

const MAX_FAVOURITES = 8;

const ICONS = { meal: UtensilsCrossed, food: Star, activity: Activity } as const;

function Favourites({ chat }: { chat: LogChat }) {
  const favourites = useFavourites();
  const [logging, setLogging] = useState<string | null>(null);
  // A food with a serve asks how many, and one measured by weight or volume without one asks how
  // much, before it logs (FR-FOOD-05, D76).
  const [asking, setAsking] = useState<Favourite | null>(null);
  // The most used, in two rows at most on a wide panel; the rest are in Libraries.
  const list = (favourites.data ?? []).slice(0, MAX_FAVOURITES);
  if (!list.length) return null;
  const log = async (favourite: Favourite, amount?: FoodAmount) => {
    setAsking(null);
    setLogging(favourite.id);
    await chat.logOne(favourite, amount);
    setLogging(null);
  };
  return (
    <>
      <ul className={styles.favourites} aria-label="Favourites">
        {list.map((favourite) => {
          const Icon = ICONS[favourite.kind];
          const asks = asksFirst(favourite);
          return (
            <li key={`${favourite.kind}-${favourite.id}`}>
              <button
                type="button"
                className={styles.chip}
                disabled={logging !== null}
                aria-expanded={asks ? asking?.id === favourite.id : undefined}
                title={`Log ${favourite.name}`}
                onClick={() => (asks ? setAsking(favourite) : void log(favourite))}
              >
                <Icon aria-hidden />
                {favourite.name}
              </button>
            </li>
          );
        })}
      </ul>
      {asking && (
        <FoodAmountForm
          key={asking.id}
          food={asking}
          onLog={(amount) => void log(asking, amount)}
          onCancel={() => setAsking(null)}
        />
      )}
    </>
  );
}

/**
 * How many serves of a library food to log, starting at 1, or, for a food measured by weight or
 * volume, how much in grams or millilitres (FR-FOOD-05, D76).
 */
export function FoodAmountForm({
  food,
  onLog,
  onCancel,
}: {
  food: Favourite;
  onLog: (amount: FoodAmount) => void;
  onCancel: () => void;
}) {
  const [inServes, setInServes] = useState(food.serve !== undefined);
  const [typed, setTyped] = useState(inServes ? '1' : '');
  const amount = Number(typed.trim().replace(',', '.'));
  const valid =
    typed.trim() !== '' && Number.isFinite(amount) && amount > 0 && amount <= (inServes ? 100 : 100_000);
  const serve = serveInWords(food);
  const switchTo = (serves: boolean) => {
    setInServes(serves);
    setTyped(serves ? '1' : '');
  };
  return (
    <form
      className={styles.amount}
      aria-label={inServes ? `How many ${food.name}` : `How much ${food.name}`}
      onSubmit={(event) => {
        event.preventDefault();
        if (valid) onLog({ value: amount, in: inServes ? 'serves' : (food.unit ?? 'serves') });
      }}
      onKeyDown={(event) => {
        if (event.key === 'Escape') onCancel();
      }}
    >
      <label>
        {inServes ? 'How many?' : `How much ${food.name}?`}
        <span className={styles.amountField}>
          <input
            autoFocus
            inputMode="decimal"
            value={typed}
            onFocus={(event) => event.currentTarget.select()}
            onChange={(event) => setTyped(event.target.value)}
          />
          {inServes ? serve ? <span className="muted">× {serve}</span> : null : food.unit}
        </span>
      </label>
      {food.serve !== undefined && food.unit && (
        <Segmented
          label="Log in"
          size="small"
          segments={[
            { value: 'serves', label: 'Serves' },
            { value: 'amount', label: food.unit },
          ]}
          value={inServes ? 'serves' : 'amount'}
          onChange={(value) => switchTo(value === 'serves')}
        />
      )}
      <Button type="submit" variant="primary" disabled={!valid}>
        Log it
      </Button>
      <Button variant="ghost" onClick={onCancel}>
        Cancel
      </Button>
    </form>
  );
}

function Composer({
  chat,
  photos,
  note,
  onPhotos,
  onRemovePhoto,
  onSent,
}: {
  chat: LogChat;
  photos: File[];
  note: string | null;
  onPhotos: (files: File[]) => void;
  onRemovePhoto: (index: number) => void;
  onSent: () => void;
}) {
  const panel = usePanel();
  const [draft, setDraft] = useState('');
  const input = useRef<HTMLTextAreaElement>(null);
  const picker = useRef<HTMLInputElement>(null);
  const [previews, setPreviews] = useState<string[]>([]);

  useEffect(() => {
    if (panel.askFocus > 0) input.current?.focus();
  }, [panel.askFocus]);

  // Text handed over from Find or add starts the input, ready to send (FR-WEB-15).
  const handed = panel.logDraft;
  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (handed) setDraft(handed.text);
  }, [handed]);

  useEffect(() => {
    const urls = photos.map((photo) => URL.createObjectURL(photo));
    // The previews follow the photos chosen; the URLs are let go with them.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setPreviews(urls);
    return () => urls.forEach((url) => URL.revokeObjectURL(url));
  }, [photos]);

  // Text is taken while the coach works and goes next; photos start a conversation of their own,
  // so they wait for the reply.
  const ready = chat.state === 'ready' && chat.canSend;
  const canSend = ready && (photos.length > 0 ? !chat.sending : draft.trim().length > 0);

  function submit(event?: FormEvent) {
    event?.preventDefault();
    if (!canSend) return;
    const text = draft;
    setDraft('');
    if (photos.length) void chat.sendPhotos(photos, text);
    else void chat.send(text);
    onSent();
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  return (
    <form className={styles.composer} onSubmit={submit}>
      {photos.length > 0 && (
        <ul className={styles.staged} aria-label="Photos to send">
          {photos.map((photo, index) => (
            <li key={`${photo.name}-${index}`}>
              {previews[index] && <img src={previews[index]} alt="" />}
              <IconButton label={`Remove ${photo.name}`} onClick={() => onRemovePhoto(index)}>
                <X aria-hidden />
              </IconButton>
            </li>
          ))}
        </ul>
      )}
      {note && <p className={styles.note}>{note}</p>}
      <div className={styles.input}>
        <IconButton
          label="Add photos of a meal or a label"
          onClick={() => picker.current?.click()}
          disabled={photos.length >= MAX_PHOTOS}
        >
          <ImagePlus aria-hidden />
        </IconButton>
        <input
          ref={picker}
          type="file"
          accept="image/jpeg,image/png"
          multiple
          hidden
          data-testid="photo-picker"
          onChange={(event) => {
            onPhotos(Array.from(event.target.files ?? []));
            event.target.value = '';
            input.current?.focus();
          }}
        />
        <label htmlFor="log-input" className="visually-hidden">
          Log or ask
        </label>
        <textarea
          id="log-input"
          ref={input}
          rows={1}
          value={draft}
          maxLength={8000}
          placeholder={photos.length ? 'Say what’s in them (optional)…' : 'Log or ask…'}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={onKeyDown}
          onPaste={(event) => {
            const files = Array.from(event.clipboardData.files);
            if (files.length) {
              event.preventDefault();
              onPhotos(files);
            }
          }}
        />
        <button type="submit" className={styles.send} aria-label="Send" disabled={!canSend}>
          <ArrowUp aria-hidden />
        </button>
      </div>
    </form>
  );
}
