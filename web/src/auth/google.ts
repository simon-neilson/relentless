// Google Identity Services: Google's own sign-in button, which returns an ID token for our OAuth
// web client (FR-WEB-02, ADR 0003). The script is Google's and is the page's only third-party load.

const SCRIPT = 'https://accounts.google.com/gsi/client';

interface CredentialResponse {
  credential: string;
}

interface GoogleIdentity {
  accounts: {
    id: {
      initialize(options: {
        client_id: string;
        callback: (response: CredentialResponse) => void;
        auto_select?: boolean;
        cancel_on_tap_outside?: boolean;
        use_fedcm_for_prompt?: boolean;
      }): void;
      renderButton(
        parent: HTMLElement,
        options: { theme: string; size: string; shape: string; text: string; width?: number },
      ): void;
      disableAutoSelect(): void;
    };
  };
}

declare global {
  interface Window {
    google?: GoogleIdentity;
  }
}

let loading: Promise<GoogleIdentity> | undefined;

export function googleClientId(): string | undefined {
  const id = import.meta.env.VITE_GOOGLE_CLIENT_ID?.trim();
  return id ? id : undefined;
}

function load(): Promise<GoogleIdentity> {
  loading ??= new Promise((resolve, reject) => {
    if (window.google) {
      resolve(window.google);
      return;
    }
    const script = document.createElement('script');
    script.src = SCRIPT;
    script.async = true;
    script.onload = () =>
      window.google ? resolve(window.google) : reject(new Error('Google sign-in missing'));
    script.onerror = () => {
      loading = undefined;
      reject(new Error("Couldn't load Google sign-in"));
    };
    document.head.appendChild(script);
  });
  return loading;
}

/** Renders Google's button into `parent`; `onToken` gets the ID token after the person signs in. */
export async function renderGoogleButton(
  parent: HTMLElement,
  clientId: string,
  onToken: (idToken: string) => void,
): Promise<void> {
  const google = await load();
  google.accounts.id.initialize({
    client_id: clientId,
    callback: (response) => onToken(response.credential),
    cancel_on_tap_outside: true,
    use_fedcm_for_prompt: true,
  });
  google.accounts.id.renderButton(parent, {
    theme: 'filled_black',
    size: 'large',
    shape: 'pill',
    text: 'continue_with',
    width: 300,
  });
}

/** After signing out, don't sign straight back in with the same account. */
export function forgetGoogleChoice(): void {
  window.google?.accounts.id.disableAutoSelect();
}
