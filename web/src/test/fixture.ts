/**
 * Every level of [T] made optional, for a test that builds a response with only the fields it reads.
 */
export type Partly<T> = T extends readonly (infer U)[]
  ? Partly<U>[]
  : T extends object
    ? { [K in keyof T]?: Partly<T[K]> }
    : T;

/**
 * A response with only the fields a test reads, typed as the whole response.
 *
 * The API marks every field the server always sends as required, so a real response has them all. A
 * test that checks one rule needn't spell out the rest: the fields it leaves out are undefined, and
 * the code under test must not read them. [T] comes from where the value goes, such as the parameter
 * it's passed to.
 */
export function fixture<T>(fields: NoInfer<Partly<T>>): T {
  return fields as T;
}
