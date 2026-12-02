// How the coach's Markdown is read (the phone's CoachMarkdown and BriefingDigest). Figures cite
// their working as {{stat:…}} and context as {{ctx:…}}; those markers are dropped from the text.
// A chart is a line of its own, {{chart:…}}, and so is a setting change the coach offers to
// preview, {{preview:key=value|Plain name|current}} (FR-TRD-11).

import { unified } from 'unified';
import remarkParse from 'remark-parse';
import remarkGfm from 'remark-gfm';
import type { Nodes, Parents, Root, RootContent } from 'mdast';

const REFERENCE = /[ \t]*\{\{(?:stat|ctx):[^{}\n]*\}\}/g;
export const CHART_LINE = /^\s*\{\{chart:([^{}\n]*)\}\}\s*$/;
const PREVIEW_LINE = /^\s*\{\{preview:([a-zA-Z0-9_.]+)=([^|{}\n]+)\|([^|{}\n]*)\|([^|{}\n]*)\}\}\s*$/;

/** A setting change the coach offers about a figure. The backend keeps only changes it checked. */
export interface PreviewMarker {
  key: string;
  /** A number, true or false, or a choice. */
  value: number | boolean | string;
  name: string;
  /** The setting's value now; null when it's unset. */
  current: number | boolean | string | null;
}

function markerValue(text: string): number | boolean | string {
  if (text === 'true') return true;
  if (text === 'false') return false;
  const number = Number(text);
  return text !== '' && Number.isFinite(number) ? number : text;
}

/** The preview a line offers, or null when it isn't a preview line. */
export function previewOf(line: string): PreviewMarker | null {
  const match = PREVIEW_LINE.exec(line);
  if (!match) return null;
  const current = match[4]!.trim();
  return {
    key: match[1]!,
    value: markerValue(match[2]!.trim()),
    name: match[3]!.trim(),
    current: current === 'null' ? null : markerValue(current),
  };
}

export function withoutReferences(source: string): string {
  return source.replace(REFERENCE, '');
}

export function parse(source: string): Root {
  return unified().use(remarkParse).use(remarkGfm).parse(source);
}

function textOf(node: Nodes): string {
  if ('value' in node && typeof node.value === 'string') return node.value;
  if ('children' in node) return (node.children as Nodes[]).map(textOf).join('');
  return '';
}

function slice(source: string, node: Nodes): string | null {
  const start = node.position?.start.offset;
  const end = node.position?.end.offset;
  if (start == null || end == null) return null;
  const text = source.slice(start, end).trim();
  return text ? text : null;
}

const BLOCKS = new Set(['paragraph', 'list', 'listItem', 'blockquote', 'code', 'table', 'heading']);

/** The first run of words inside a quote or list, as Markdown. */
function firstInline(source: string, parent: Parents): string | null {
  const children = parent.children as RootContent[];
  if (!children.some((child) => BLOCKS.has(child.type))) {
    return textOf(parent).trim() ? slice(source, parent) : null;
  }
  for (const child of children) {
    if (child.type === 'paragraph') {
      if (textOf(child).trim()) return slice(source, child);
    } else if (child.type === 'listItem' || child.type === 'blockquote' || child.type === 'list') {
      const found = firstInline(source, child);
      if (found) return found;
    }
  }
  return null;
}

export interface BriefingDigest {
  /** The line to lead with, as inline Markdown: the callout, else the first paragraph or bullet. */
  headline: string | null;
  /** The briefing's headings without their emoji, at most four. */
  topics: string[];
}

const LEADING_SYMBOLS = /^[^\p{L}\p{N}]+/u;

/** What Today shows of a briefing. It never leads with a table: the goals card shows those. */
export function digest(markdown: string | null | undefined): BriefingDigest {
  if (!markdown?.trim()) return { headline: null, topics: [] };
  const source = withoutReferences(markdown)
    .split('\n')
    .filter((line) => !CHART_LINE.test(line))
    .join('\n');
  let callout: string | null = null;
  let prose: string | null = null;
  const topics: string[] = [];
  for (const node of parse(source).children) {
    switch (node.type) {
      case 'heading': {
        const topic = textOf(node).replace(LEADING_SYMBOLS, '').trim();
        if (topic && topics.length < 4) topics.push(topic);
        break;
      }
      case 'blockquote':
        callout ??= firstInline(source, node);
        break;
      case 'paragraph':
        if (textOf(node).trim()) prose ??= slice(source, node);
        break;
      case 'list':
        prose ??= firstInline(source, node);
        break;
      default:
        break;
    }
  }
  return { headline: callout ?? prose, topics };
}
