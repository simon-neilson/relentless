/// <reference types="vite/client" />

declare const __APP_VERSION__: string;

interface ImportMetaEnv {
  /** The OAuth web client ID Google's sign-in button is issued for (ADR 0003). Not a secret. */
  readonly VITE_GOOGLE_CLIENT_ID?: string;
}
