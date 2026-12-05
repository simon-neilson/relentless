// Being approved from another device (SPEC FR-KEY-05, FR-KEY-06, ADR 0011).
//
// The page makes an X25519 key pair that never leaves its memory. The server seals this page's own
// copy of the key to the public key, and only this page can open it. What the server's
// ApprovalSeal makes: the ephemeral public key (32 bytes), a 12-byte nonce, then AES-256-GCM
// ciphertext with its 16-byte tag, under a key from HKDF-SHA256 over the shared secret, salted with
// both public keys.

const INFO = new TextEncoder().encode('relentless device approval v1');
const KEY_BYTES = 32;
const NONCE_BYTES = 12;

export function toBase64Url(bytes: Uint8Array): string {
  let text = '';
  bytes.forEach((byte) => (text += String.fromCharCode(byte)));
  return btoa(text).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function fromBase64Url(text: string): Uint8Array {
  const plain = atob(text.replace(/-/g, '+').replace(/_/g, '/'));
  return Uint8Array.from(plain, (c) => c.charCodeAt(0));
}

export interface ApprovalKeys {
  /** The raw 32-byte public key, base64url, as the API takes it. */
  publicKey: string;
  /** Opens what the server sealed to this key pair: the page's copy, as its header carries it. */
  open(sealed: string): Promise<string>;
}

/** Whether this browser can be approved: it needs X25519 in Web Crypto. */
export async function canBeApproved(): Promise<boolean> {
  try {
    await crypto.subtle.generateKey({ name: 'X25519' }, false, ['deriveBits']);
    return true;
  } catch {
    return false;
  }
}

/** A fresh key pair for one request. The private key can't be exported. */
export async function approvalKeys(): Promise<ApprovalKeys> {
  const pair = (await crypto.subtle.generateKey({ name: 'X25519' }, false, ['deriveBits'])) as CryptoKeyPair;
  return keysFrom(pair.privateKey, new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey)));
}

/** From a raw private key and its public key, both base64url: for tests. */
export async function approvalKeysFrom(privateKey: string, publicKey: string): Promise<ApprovalKeys> {
  const key = await crypto.subtle.importKey(
    'jwk',
    { kty: 'OKP', crv: 'X25519', d: privateKey, x: publicKey },
    { name: 'X25519' },
    false,
    ['deriveBits'],
  );
  return keysFrom(key, fromBase64Url(publicKey));
}

/** A copy of the bytes in a buffer of their own, as Web Crypto's types want. */
function bytes(view: Uint8Array): Uint8Array<ArrayBuffer> {
  return new Uint8Array(view);
}

function keysFrom(privateKey: CryptoKey, publicKey: Uint8Array): ApprovalKeys {
  return {
    publicKey: toBase64Url(publicKey),
    async open(sealedText: string): Promise<string> {
      const sealed = fromBase64Url(sealedText);
      const ephemeral = sealed.slice(0, KEY_BYTES);
      const nonce = sealed.slice(KEY_BYTES, KEY_BYTES + NONCE_BYTES);
      const box = sealed.slice(KEY_BYTES + NONCE_BYTES);
      const theirs = await crypto.subtle.importKey('raw', bytes(ephemeral), { name: 'X25519' }, false, []);
      const shared = await crypto.subtle.deriveBits({ name: 'X25519', public: theirs }, privateKey, 256);
      const hkdf = await crypto.subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
      const salt = new Uint8Array(KEY_BYTES * 2);
      salt.set(ephemeral, 0);
      salt.set(publicKey, KEY_BYTES);
      const key = await crypto.subtle.deriveKey(
        { name: 'HKDF', hash: 'SHA-256', salt, info: INFO },
        hkdf,
        { name: 'AES-GCM', length: 256 },
        false,
        ['decrypt'],
      );
      const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bytes(nonce) }, key, bytes(box));
      return new TextDecoder().decode(plain);
    },
  };
}
