// Seals a copy as the server's ApprovalSeal does, so tests can play the approving side: an
// ephemeral X25519 key, HKDF-SHA256 salted with both public keys, then AES-256-GCM.

import { fromBase64Url, toBase64Url } from '../auth/approval';

export async function sealCopy(recipient: string, copy: string): Promise<string> {
  const theirs = fromBase64Url(recipient);
  const pair = (await crypto.subtle.generateKey({ name: 'X25519' }, true, ['deriveBits'])) as CryptoKeyPair;
  const mine = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey));
  const publicKey = await crypto.subtle.importKey(
    'raw',
    new Uint8Array(theirs),
    { name: 'X25519' },
    false,
    [],
  );
  const shared = await crypto.subtle.deriveBits({ name: 'X25519', public: publicKey }, pair.privateKey, 256);
  const hkdf = await crypto.subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
  const key = await crypto.subtle.deriveKey(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: new Uint8Array([...mine, ...theirs]),
      info: new TextEncoder().encode('relentless device approval v1'),
    },
    hkdf,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt'],
  );
  const nonce = crypto.getRandomValues(new Uint8Array(12));
  const box = new Uint8Array(
    await crypto.subtle.encrypt({ name: 'AES-GCM', iv: nonce }, key, new TextEncoder().encode(copy)),
  );
  return toBase64Url(new Uint8Array([...mine, ...nonce, ...box]));
}
