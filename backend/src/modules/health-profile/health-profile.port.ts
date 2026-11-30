export const HEALTH_SEX = ['FEMALE', 'MALE', 'OTHER', 'UNSPECIFIED'] as const;
export type HealthSex = typeof HEALTH_SEX[number];
export type EntryKind = 'ALLERGY' | 'MEDICAL_HISTORY' | 'MEDICATION';
export interface NamedEntry { name: string; notes: string | null }
export interface MedicationEntry extends NamedEntry { startDate: string | null; endDate: string | null }
export interface ProfileChange {
  expectedVersion: number;
  birthDate?: string | null;
  sex?: HealthSex;
  bloodType?: string | null;
  notes?: string | null;
  allergies?: NamedEntry[];
  medicalHistory?: NamedEntry[];
  currentMedications?: MedicationEntry[];
}
export interface StoredProfile {
  birthDate: Date | null;
  sex: HealthSex;
  bloodType: string | null;
  notes: string | null;
  version: number;
  createdAt: Date;
  updatedAt: Date;
  entries: { kind: EntryKind; position: number; name: string; notes: string | null; startDate: Date | null; endDate: Date | null }[];
}
export abstract class HealthProfileRepository {
  abstract get(scope: object, owner: string): Promise<StoredProfile | null>;
  abstract update(scope: object, owner: string, change: ProfileChange): Promise<StoredProfile>;
}
