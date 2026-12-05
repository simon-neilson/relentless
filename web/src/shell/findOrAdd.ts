// Find or add (FR-WEB-15): what a typed name finds, and what the rest of the text becomes.

/** Something Find or add can jump to: a goal, a chart, a category, a screen or a setting. */
export interface Destination {
  kind: 'Goal' | 'Chart' | 'Category' | 'Screen' | 'Setting';
  label: string;
  path: string;
}

/** What Find or add offers for some text, in order: matches to jump to, then logging or asking. */
export type Choice = { type: 'go'; to: Destination } | { type: 'log' | 'ask'; text: string };

const QUESTION_WORDS =
  /^(how|what|why|when|where|which|who|should|can|could|is|are|am|do|does|did|will|would|was|were)\b/i;

/** Whether text reads as a question for the coach rather than something to log (FR-NLI-10). */
export function readsAsQuestion(text: string): boolean {
  const trimmed = text.trim();
  return trimmed.endsWith('?') || QUESTION_WORDS.test(trimmed);
}

/**
 * The choices for [text]: each destination whose name has every typed word, names that start with
 * the text first, at most [limit] of them; then [settings], already matched as Search settings
 * matches (FR-SET-08), under their own heading; then logging it and asking the coach, the one it
 * reads as first. Nothing typed offers nothing.
 */
export function choicesFor(
  text: string,
  all: readonly Destination[],
  limit = 6,
  settings: readonly Destination[] = [],
): Choice[] {
  const query = text.trim().toLowerCase();
  if (!query) return [];
  const words = query.split(/\s+/);
  const found = all
    .filter((d) => {
      const name = d.label.toLowerCase();
      return words.every((w) => name.includes(w));
    })
    .sort(
      (a, b) =>
        Number(!a.label.toLowerCase().startsWith(query)) - Number(!b.label.toLowerCase().startsWith(query)),
    )
    .slice(0, limit)
    .map((to): Choice => ({ type: 'go', to }));
  const trimmed = text.trim();
  const add: Choice[] = readsAsQuestion(trimmed)
    ? [
        { type: 'ask', text: trimmed },
        { type: 'log', text: trimmed },
      ]
    : [
        { type: 'log', text: trimmed },
        { type: 'ask', text: trimmed },
      ];
  const settingChoices = settings.map((to): Choice => ({ type: 'go', to }));
  return [...found, ...settingChoices, ...add];
}
