import { Fragment, type ReactNode } from 'react';
import Markdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { LineChart } from 'lucide-react';
import { CHART_LINE, previewOf, withoutReferences, type PreviewMarker } from './markdown';
import styles from './CoachMarkdown.module.css';

/**
 * The coach's Markdown, as selectable text (WEB.md §6): GitHub-flavoured, with no raw HTML, and
 * its working markers dropped. A chart line shows as a note until Trends can draw it here. A preview
 * line becomes what {@code preview} draws, or is dropped where nothing can preview it.
 */
export function CoachMarkdown({
  source,
  inline = false,
  preview,
}: {
  source: string;
  inline?: boolean;
  preview?: (marker: PreviewMarker) => ReactNode;
}) {
  const text = withoutReferences(source)
    .split('\n')
    .filter((line) => (preview && !inline) || !previewOf(line))
    .join('\n');
  if (inline) {
    return (
      <span className={styles.inline}>
        <Markdown remarkPlugins={[remarkGfm]} components={{ p: Fragment }}>
          {text}
        </Markdown>
      </span>
    );
  }
  const parts: { chart?: string; markdown?: string; preview?: PreviewMarker }[] = [];
  let run: string[] = [];
  for (const line of text.split('\n')) {
    const chart = CHART_LINE.exec(line);
    const marker = previewOf(line);
    if (marker) {
      if (run.length) parts.push({ markdown: run.join('\n') });
      run = [];
      parts.push({ preview: marker });
    } else if (chart) {
      if (run.length) parts.push({ markdown: run.join('\n') });
      run = [];
      parts.push({ chart: chart[1] });
    } else {
      run.push(line);
    }
  }
  if (run.length) parts.push({ markdown: run.join('\n') });
  return (
    <div className={styles.body}>
      {parts.map((part, index) =>
        part.preview ? (
          <Fragment key={index}>{preview?.(part.preview)}</Fragment>
        ) : part.chart !== undefined ? (
          // INTEGRATION(M11): draw the coach's charts once the Trends workbench's chart lands.
          <p key={index} className={styles.chart}>
            <LineChart aria-hidden /> {chartInWords(part.chart)}
          </p>
        ) : (
          <Markdown key={index} remarkPlugins={[remarkGfm]}>
            {part.markdown}
          </Markdown>
        ),
      )}
    </div>
  );
}

/** "weight:2026-11-01:2026-12-01" as "A chart of weight, 2026-11-01 to 2026-12-01". */
function chartInWords(spec: string): string {
  const [kind, from, to] = spec.split(':');
  const what = (kind ?? 'your data').replace(/[._]/g, ' ');
  return from && to ? `A chart of ${what}, ${from} to ${to}` : `A chart of ${what}`;
}
