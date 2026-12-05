import { Injectable } from '@nestjs/common';
import type { GoalConfig, SourcePolicy } from './activity.input.js';
export interface Metadata { id: string; userId: string; version: number; idempotencyKey: string | null; creationDigest: string | null; contractVersion: number | null; createdAt: Date; updatedAt: Date }
export interface Workout extends Metadata { activityType: string; startedAt: Date; endedAt: Date | null; startNs: bigint; endNs: bigint | null; durationSeconds: number | null;
  distanceMeters: number | null; caloriesBurnedKcal: number | null; steps: number | null; note: string | null; sourceType: string; sourceApp: string | null; sourceDevice: string | null; sourceRecordId: string | null; deletedAt: Date | null }
export interface Goal extends Metadata { type: string; targetValue: number; unit: string; period: string; startDate: string; endDate: string | null; active: boolean;
  timezone: string | null; status: string | null; sourcePolicy: SourcePolicy | null; endedAt: Date | null }
export interface Revision { id: string; userId: string; goalId: string; version: number; effectiveDate: string; configuration: GoalConfig; createdAt: Date }
export interface Suggestion extends Metadata { activityGoalId: string | null; title: string; description: string; rationale: string | null; status: string; generatedAt: Date; expiresAt: Date | null; choice: Record<string, unknown> | null }
export interface Scan { from: bigint; to: bigint; overlap: boolean; sourceType: string | null; activityType: string | null }
export interface WorkoutQuery { page: number; pageSize: number; from: Date | null; to: Date | null; sourceType: string | null; activityType: string | null }
export interface ActivityRecords {
  activeManagedGoals(owner: string): Promise<{ ids: string[]; total: number }>;
  workout(owner: string, id: string): Promise<Workout | null>;
  workoutByKey(owner: string, key: string): Promise<Workout | null>;
  workouts(owner: string, query: WorkoutQuery): Promise<{ rows: Workout[]; total: number }>;
  scan(owner: string, query: Scan): Promise<Workout[]>;
  saveWorkout(value: Workout, timeChanged: boolean): Promise<void>;
  goal(owner: string, id: string): Promise<Goal | null>;
  goalByKey(owner: string, key: string): Promise<Goal | null>;
  goals(owner: string, page: number, pageSize: number, type: string | null, status: string | null): Promise<{ rows: Goal[]; total: number }>;
  overlappingGoals(value: GoalConfig, owner: string): Promise<boolean>;
  saveGoal(value: Goal): Promise<void>;
  appendRevision(value: Revision): Promise<void>;
  revisions(owner: string, goalId: string, page: number, pageSize: number): Promise<{ rows: Revision[]; total: number }>;
  effectiveRevision(owner: string, goalId: string, anchor: string): Promise<Revision | null>;
  suggestion(owner: string, id: string): Promise<Suggestion | null>;
  suggestionByKey(owner: string, key: string): Promise<Suggestion | null>;
  suggestions(owner: string, page: number, pageSize: number, status: string | null): Promise<{ rows: Suggestion[]; total: number }>;
  saveSuggestion(value: Suggestion): Promise<void>;
}
export abstract class ActivityRepository { abstract in(scope: object): ActivityRecords }
@Injectable() export class ActivityClock { now(): Date { return new Date(); } }
export interface Observation { id: string; start: bigint; end: bigint | null; valid: boolean; steps: number | null; distance: number | null; kcal: number | null }
