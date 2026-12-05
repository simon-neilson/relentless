// Your key on the web (SPEC §4.23): custody, the key's copies, approving a device and a new recovery
// code. Going Private is done on the phone, which keeps a copy of its own; this page's copy lives
// only as long as the tab (FR-KEY-06).

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, ApiError, data } from '../../api/client';
import type { components } from '../../api/schema';
import { makePasskey, NoPrfError } from '../../auth/passkey';

export type KeyStatus = components['schemas']['KeyStatusResponse'];
export type KeyCopy = components['schemas']['KeyCopyView'];

const keyKey = ['me', 'key'] as const;

export function useYourKey() {
  return useQuery({
    queryKey: keyKey,
    queryFn: async () => data(await api.GET('/api/v1/me/key')),
  });
}

/** Approves a new device by the six digits it shows. False when no device is waiting with them. */
export function useApproveDevice() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (code: string) => {
      const result = await api.POST('/api/v1/me/key/approvals/approve', { body: { code } });
      if (result.response.status === 404) return false;
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
      return true;
    },
    onSettled: () => client.invalidateQueries({ queryKey: keyKey }),
  });
}

export function useRemoveCopy() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      const result = await api.DELETE('/api/v1/me/key/copies/{id}', { params: { path: { id } } });
      if (!result.response.ok && result.response.status !== 404) {
        throw new ApiError(result.response.status, result.error);
      }
    },
    onSettled: () => client.invalidateQueries({ queryKey: keyKey }),
  });
}

/**
 * Makes a passkey and adds its copy of the key (FR-KEY-03). Throws NoPrfError when the passkey's
 * manager can't make the secret, and PasskeyCancelledError when the person closes the prompt.
 */
export function useAddPasskey() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (account: { id: string; name: string }) => {
      const made = await makePasskey(account);
      data(
        await api.POST('/api/v1/me/key/copies', {
          body: { kind: 'PASSKEY', label: 'Passkey', secret: made.secret, credentialId: made.credentialId },
        }),
      );
    },
    onSettled: () => client.invalidateQueries({ queryKey: keyKey }),
  });
}

/** A new recovery code, shown once. The old one stops working. */
export function useNewRecoveryCode() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async () => data(await api.POST('/api/v1/me/key/recovery-code')).code ?? '',
    onSettled: () => client.invalidateQueries({ queryKey: keyKey }),
  });
}

export function useGoStandard() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async () => data(await api.POST('/api/v1/me/key/standard')),
    onSuccess: (status) => client.setQueryData(keyKey, status),
  });
}

/** A copy's name in the list. */
export function copyName(copy: KeyCopy): string {
  switch (copy.kind) {
    case 'KMS':
      return 'Relentless’s copy';
    case 'RECOVERY':
      return 'Recovery code';
    case 'PASSKEY':
      return copy.label ?? 'A passkey';
    default:
      return copy.label ?? 'A device';
  }
}

/** What a problem with the key means, in words. */
export function keyProblem(error: unknown): string {
  if (error instanceof NoPrfError) {
    return 'That passkey can’t hold a copy of your key. Try one saved in Google Password Manager, iCloud Keychain or a security key.';
  }
  if (error instanceof ApiError && error.status === 409) {
    return 'That would leave no way to unlock your data. Keep at least one other copy.';
  }
  if (error instanceof ApiError && error.status === 423) {
    return 'This page needs to be unlocked first.';
  }
  return 'That didn’t work. Try again.';
}
