/** An exercise's page (FR-TRN-47, D61), under Libraries → Exercises. */
export function exercisePath(exerciseId: string): string {
  return `/you/libraries/exercises/${encodeURIComponent(exerciseId)}`;
}
