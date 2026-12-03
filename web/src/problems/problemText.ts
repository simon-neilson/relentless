// Takes anything that could be health data or a person's words out of a problem report before it
// leaves the browser (SPEC FR-ADM-15): numbers become #, quoted text "…", email addresses @ and ids
// {id}. The server does the same again.

const EMAIL = /[\w.+-]+@[\w-]+(\.[\w-]+)+/g;
const UUID = /[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/g;
const LONG_HEX = /\b[0-9a-fA-F]{16,}\b/g;
const QUOTED = /"[^"\n]*"|“[^”\n]*”|‘[^’\n]*’|'[^'\n]*'/g;
const NUMBER = /\d+(?:[.,]\d+)*/g;
const STACK_NUMBER = /(?<![:#\d])\d+(?:[.,]\d+)*/g;
const DATE = /\d{4}-\d{2}-\d{2}(?:T[\d:.]+Z?)?/g;
const ID_SEGMENT = /\/(?:\d+(?:[.,]\d+)*|\{id\})(?=\/|$)/g;

function common(text: string): string {
  return text
    .replace(EMAIL, '@')
    .replace(UUID, '{id}')
    .replace(LONG_HEX, '{id}')
    .replace(QUOTED, (quoted) => `${quoted[0]}…${quoted[quoted.length - 1]}`);
}

/** A message: one line, at most 300 characters. */
export function detailText(text: string | null | undefined): string {
  if (!text) return '';
  return common(text).replace(/\n/g, ' ').replace(NUMBER, '#').replace(/\s+/g, ' ').trim().slice(0, 300);
}

/** Code locations: line and column numbers stay, other numbers go. */
export function stackText(text: string | null | undefined): string {
  if (!text) return '';
  return common(text).replace(STACK_NUMBER, '#').trim().split('\n').slice(0, 30).join('\n').slice(0, 4000);
}

/** A route: the path only, ids and number segments as {id}, dates as {date}, no query string. */
export function routeText(text: string | null | undefined): string {
  if (!text) return '';
  let path = text.trim();
  try {
    path = new URL(path, 'https://relentless.invalid').pathname;
  } catch {
    path = path.split(/[?#]/)[0] ?? '';
  }
  return path
    .replace(UUID, '{id}')
    .replace(LONG_HEX, '{id}')
    .replace(EMAIL, '@')
    .replace(DATE, '{date}')
    .replace(ID_SEGMENT, '/{id}')
    .slice(0, 120);
}
