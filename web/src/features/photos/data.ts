import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { api, ApiError, authFetch, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type BodyPhoto = Schemas['BodyPhotoView'];
export type Pose = NonNullable<BodyPhoto['pose']>;
export type Comparison = Schemas['BodyPhotoComparison'];
export type Change = Schemas['BodyPhotoChange'];
export type Level = Schemas['BodyPhotoLevel'];
export type Analysis = Schemas['BodyPhotoAnalysis'];
export type AnalysisResult = Schemas['BodyPhotoAnalysisResult'];
export type Added = Schemas['BodyPhotoAdded'];

export const POSES: { value: Pose; label: string }[] = [
  { value: 'FRONT', label: 'Front' },
  { value: 'SIDE', label: 'Side' },
  { value: 'BACK', label: 'Back' },
];

export const poseLabel = (pose: string | undefined) => POSES.find((p) => p.value === pose)?.label ?? '';

export const photoKeys = {
  all: ['body-photos'] as const,
  list: ['body-photos', 'list'] as const,
  consent: ['body-photos', 'consent'] as const,
  image: (id: string) => ['body-photos', 'image', id] as const,
  compare: (a: string, b: string) => ['body-photos', 'compare', a, b] as const,
  analysis: (a: string, b: string | null) => ['body-photos', 'analysis', a, b] as const,
};

/** Every photo kept, oldest first. */
export function usePhotos() {
  return useQuery({
    queryKey: photoKeys.list,
    queryFn: async () =>
      data(await api.GET('/api/v1/body-photos', { params: { query: { from: '1990-01-01' } } })).photos ?? [],
  });
}

export function useConsent() {
  return useQuery({
    queryKey: photoKeys.consent,
    queryFn: async () => data(await api.GET('/api/v1/body-photos/consent')),
  });
}

export function useComparison(a: string | undefined, b: string | undefined) {
  return useQuery({
    queryKey: photoKeys.compare(a ?? '', b ?? ''),
    enabled: !!a && !!b && a !== b,
    queryFn: async () =>
      data(await api.GET('/api/v1/body-photos/compare', { params: { query: { a: a!, b: b! } } })),
  });
}

/** The fat and muscle reading of a photo against an earlier one (FR-PHOTO-12). Kept by the server, so asking again is free. */
export function useAnalysis(photoId: string, comparedWith: string | null) {
  return useQuery({
    queryKey: photoKeys.analysis(photoId, comparedWith),
    queryFn: async () =>
      data(await api.POST('/api/v1/body-photos/analysis', { body: { photoId, comparedWith } })),
    staleTime: Infinity,
    retry: false,
  });
}

/**
 * A photo's processed image as a blob URL (FR-WEB-11): fetched with the access token, held only
 * in memory while something shows it, and revoked when it's gone.
 */
export function usePhotoUrl(id: string | undefined): string | null {
  const image = useQuery({
    queryKey: photoKeys.image(id ?? ''),
    enabled: !!id,
    queryFn: async () => {
      const response = await authFetch(new Request(`/api/v1/body-photos/${id}/image`));
      if (!response.ok) throw new ApiError(response.status, null);
      return response.blob();
    },
    staleTime: Infinity,
    gcTime: 0,
  });
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    if (!image.data) return;
    const next = URL.createObjectURL(image.data);
    // The URL is an outside resource that must be revoked, so it's made and dropped here, not in render.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setUrl(next);
    return () => {
      URL.revokeObjectURL(next);
      setUrl(null);
    };
  }, [image.data]);
  return url;
}

/** What went wrong with a call, in the server's words when it gave some. */
export function problemText(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.body && typeof error.body === 'object') {
    const detail = (error.body as { detail?: unknown }).detail;
    if (typeof detail === 'string' && detail) return detail;
  }
  return fallback;
}

/** Adds one cleaned photo: the server finds its pose, processes it and saves it (FR-PHOTO-11). */
export async function addPhoto(jpeg: Blob, takenOn: string | null, key: string): Promise<Added> {
  const form = new FormData();
  form.append('photo', jpeg, 'photo.jpg');
  if (takenOn) form.append('occurredOn', takenOn);
  return data(
    await api.POST('/api/v1/body-photos/add', {
      params: { header: { 'Idempotency-Key': key } },
      body: form as unknown as { photo: string; occurredOn?: string },
      bodySerializer: (body) => body as unknown as FormData,
    }),
  );
}

export function useRemovePhoto() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) =>
      data(await api.DELETE('/api/v1/body-photos/{id}', { params: { path: { id } } })),
    onSuccess: () => client.invalidateQueries({ queryKey: photoKeys.list }),
  });
}

// Words for what the engine and the analysis return, as the phone has them.

const LEVELS: Record<string, string> = {
  neck: 'Neck',
  shoulders: 'Shoulders',
  chest: 'Chest',
  upperArm: 'Upper arm',
  waist: 'Waist',
  hips: 'Hips',
  hip: 'Hips',
  thigh: 'Thigh',
};
export const levelLabel = (level: string | undefined) => LEVELS[level ?? ''] ?? level ?? '';

const EXCLUDED: Record<string, string> = {
  ARMS_TOUCHING: 'arms in the way',
  THIGHS_TOUCHING: 'thighs touching',
};
export const excludedLabel = (reason: string | null | undefined) => EXCLUDED[reason ?? ''] ?? 'not measured';

const REGIONS: Record<string, string> = {
  shoulders: 'Shoulders',
  chest: 'Chest',
  arms: 'Arms',
  back: 'Back',
  waist: 'Abs and waist',
  hips: 'Hips and glutes',
  legs: 'Legs',
};
export const regionLabel = (region: string | undefined) => REGIONS[region ?? ''] ?? region ?? '';

const VERDICTS: Record<string, string> = {
  FAT_LOSS: 'Fat loss',
  MUSCLE_GAIN: 'Muscle gain',
  RECOMPOSITION: 'Recomposition: less fat, more muscle',
  FAT_GAIN: 'Fat gain',
  MUSCLE_LOSS: 'Muscle loss',
  FAT_AND_MUSCLE_LOSS: 'Less fat and less muscle',
  FAT_AND_MUSCLE_GAIN: 'More fat and more muscle',
};
export const verdictLabel = (verdict: string | undefined) => VERDICTS[verdict ?? ''] ?? 'No clear change';

const LIMITS: Record<string, string> = {
  POSE: 'a half-turned pose',
  PARTLY_IN_FRAME: 'the head or feet out of frame',
  CLOTHING: 'clothing',
  LIGHTING: 'lighting',
  STANCE: 'stance',
  CAMERA_ANGLE: 'the camera angle',
  PUMP_OR_FLEX: 'a flexed or pumped look',
};
export const limitLabel = (limit: string) => LIMITS[limit] ?? 'something else in the photo';

const DEFINITION: Record<string, string> = {
  LOW: 'Little definition',
  SOME: 'Some definition',
  CLEAR: 'Clear definition',
  SHARP: 'Sharp definition',
};
export const definitionLabel = (definition: string | undefined) => DEFINITION[definition ?? ''] ?? '';

const AMOUNT: Record<string, string> = { LESS: 'Less', SAME: 'Same', MORE: 'More' };
export const amountLabel = (amount: string | undefined) => AMOUNT[amount ?? ''] ?? 'Can’t tell';

/** Confident from 0.75, fairly sure from 0.5, unsure below. */
export function confidenceLabel(confidence: number): { text: string; tone: 'good' | 'warn' | 'muted' } {
  const percent = Math.round(confidence * 100);
  if (confidence >= 0.75) return { text: `Confident, ${percent} %`, tone: 'good' };
  if (confidence >= 0.5) return { text: `Fairly sure, ${percent} %`, tone: 'muted' };
  return { text: `Unsure, ${percent} %`, tone: 'warn' };
}

export const UNAVAILABLE: Record<string, string> = {
  OFF: 'Fat and muscle analysis is turned off in AI settings.',
  NO_AI_CONSENT: 'Fat and muscle analysis needs your consent to AI processing.',
  PAUSED: 'AI is paused for this month’s budget, so fat and muscle can’t be read now.',
};

/** A signed figure to one place, with a true minus: "+0.4", "−4.5", "0.0". */
export function signed(value: number | undefined): string {
  const v = value ?? 0;
  const text = Math.abs(v).toFixed(1);
  if (text === '0.0') return text;
  return `${v > 0 ? '+' : '−'}${text}`;
}

/** A share of height as a percentage to one place: 0.1764 reads "17.6 %". */
export function share(ratio: number | null | undefined): string {
  return ratio == null ? '–' : `${(ratio * 100).toFixed(1)} %`;
}

/** A body-fat range: "18–21 %", or "18.5–21 %". */
export function range(low: number | undefined, high: number | undefined): string {
  const n = (v: number | undefined) => {
    const x = v ?? 0;
    return Number.isInteger(x) ? x.toFixed(0) : x.toFixed(1);
  };
  return `${n(low)}–${n(high)} %`;
}

/** The two photos to compare by default: the first and the latest of the pose. */
export function defaultPair(photos: BodyPhoto[]): [string | undefined, string | undefined] {
  if (photos.length < 2) return [photos[0]?.id, undefined];
  return [photos[0]!.id, photos[photos.length - 1]!.id];
}

/** The photo after (+1) or before (−1) the given one, staying in range. */
export function step(photos: BodyPhoto[], id: string | undefined, by: 1 | -1): string | undefined {
  const index = photos.findIndex((p) => p.id === id);
  if (index < 0) return id;
  return photos[Math.min(photos.length - 1, Math.max(0, index + by))]!.id;
}
