// Short names for the API's schemas, all generated from backend/openapi.json.
import type { components } from './schema';

type Schemas = components['schemas'];

export type DayResponse = Schemas['DayResponse'];
export type TargetView = Schemas['TargetView'];
export type DayView = Schemas['DayView'];
export type Entry = Schemas['Entry'];
export type DayTile = Schemas['DayTile'];
export type TodayLayout = Schemas['TodayLayout'];
export type GoalProgress = Schemas['GoalProgress'];
export type TodayBriefing = Schemas['TodayBriefing'];
export type CoachOutput = Schemas['CoachOutput'];
export type CoachOutputSummary = Schemas['CoachOutputSummary'];
export type MedicalAlert = Schemas['MedicalAlert'];
