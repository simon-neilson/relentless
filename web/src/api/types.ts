// Short names for the API's schemas, all generated from backend/openapi.json.
import type { components } from './schema';

type Schemas = components['schemas'];

export type DayResponse = Schemas['DayResponse'];
export type TargetView = Schemas['TargetView'];
export type CalorieBudget = Schemas['CalorieBudget'];
export type DayView = Schemas['DayView'];
export type Entry = Schemas['Entry'];
export type DayTile = Schemas['DayTile'];
export type SyncStatus = Schemas['SyncStatus'];
export type TypeStatus = Schemas['TypeStatus'];
export type TodayLayout = Schemas['TodayLayout'];
export type GoalProgress = Schemas['GoalProgress'];
export type TodayLine = Schemas['TodayLine'];
export type TodayLineItem = Schemas['TodayLineItem'];
export type TodayBriefing = Schemas['TodayBriefing'];
export type CoachOutput = Schemas['CoachOutput'];
export type CoachOutputSummary = Schemas['CoachOutputSummary'];
export type MedicalAlert = Schemas['MedicalAlert'];

// Training (SPEC §4.5): the next session, blocks, the block grid, sessions and reports.
export type NextSession = Schemas['NextSession'];
export type BlockItem = Schemas['BlockItem'];
export type BlockGrid = Schemas['BlockGrid'];
export type BlockGridSession = Schemas['BlockGridSession'];
export type GridExercise = Schemas['GridExercise'];
export type GridSet = Schemas['GridSet'];
export type WorkoutItem = Schemas['WorkoutItem'];
export type WorkoutView = Schemas['WorkoutView'];
export type ExerciseView = Schemas['ExerciseView'];
export type SessionReport = Schemas['SessionReport'];
export type MuscleReport = Schemas['MuscleReport'];
export type MuscleRow = Schemas['MuscleRow'];
export type ExerciseReport = Schemas['ExerciseReport'];
export type WeekRecap = Schemas['WeekRecap'];
export type RecapGoal = Schemas['RecapGoal'];
export type RecapDay = Schemas['RecapDay'];
export type RecapMoment = Schemas['RecapMoment'];
export type RecapNext = Schemas['RecapNext'];
export type RecapFigure = Schemas['RecapFigure'];
export type RecapWeekItem = Schemas['RecapWeekItem'];
export type WorkoutCsvImportResult = Schemas['WorkoutCsvImportResult'];
