import { Inject, Injectable } from '@nestjs/common';
import { calendar, database, invalid, member, nullableText, object, text } from '../../common/validation/health-input.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { HEALTH_SEX, HealthProfileRepository } from './health-profile.port.js';
import type { MedicationEntry, NamedEntry, ProfileChange, StoredProfile } from './health-profile.port.js';
import type { HealthProfileDto } from './health-profile.dto.js';

const fields = ['birthDate', 'sex', 'bloodType', 'notes', 'allergies', 'medicalHistory', 'currentMedications'] as const;

@Injectable()
export class HealthProfileApplicationService {
  constructor(
    @Inject(AuthApplicationService) private readonly auth: AuthApplicationService,
    @Inject(HealthProfileRepository) private readonly profiles: HealthProfileRepository,
  ) {}

  private entries(value: unknown, medication: boolean): (NamedEntry | MedicationEntry)[] {
    if (!Array.isArray(value) || value.length > 50) return invalid();
    return value.map(raw => {
      const item = object(raw, medication ? ['name', 'notes', 'startDate', 'endDate'] : ['name', 'notes']);
      const entry = { name: text(item.name, 150, true), notes: nullableText(item.notes, 1000) };
      if (!medication) return entry;
      const startDate = calendar(item.startDate), endDate = calendar(item.endDate);
      if (startDate && endDate && startDate > endDate) return invalid();
      return { ...entry, startDate, endDate };
    });
  }

  private change(input: unknown): ProfileChange {
    const raw = object(input, ['expectedVersion', ...fields]);
    if (!Number.isInteger(raw.expectedVersion) || (raw.expectedVersion as number) < 0 || (raw.expectedVersion as number) > 2147483646) return invalid();
    if (!fields.some(field => Object.hasOwn(raw, field))) return invalid();
    const result: ProfileChange = { expectedVersion: raw.expectedVersion as number };
    if (Object.hasOwn(raw, 'birthDate')) result.birthDate = calendar(raw.birthDate, new Date().toISOString().slice(0, 10));
    if (Object.hasOwn(raw, 'sex')) result.sex = member(raw.sex, HEALTH_SEX);
    if (Object.hasOwn(raw, 'bloodType')) result.bloodType = raw.bloodType === null ? null : member(raw.bloodType, ['A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-']);
    if (Object.hasOwn(raw, 'notes')) result.notes = nullableText(raw.notes, 1000);
    if (Object.hasOwn(raw, 'allergies')) result.allergies = this.entries(raw.allergies, false);
    if (Object.hasOwn(raw, 'medicalHistory')) result.medicalHistory = this.entries(raw.medicalHistory, false);
    if (Object.hasOwn(raw, 'currentMedications')) result.currentMedications = this.entries(raw.currentMedications, true) as MedicationEntry[];
    return result;
  }

  private view(profile: StoredProfile | null): HealthProfileDto {
    const entries = (kind: string) => profile?.entries.filter(entry => entry.kind === kind).sort((a,b) => a.position - b.position) ?? [];
    const named = (kind: string) => entries(kind).map(entry => ({ name: entry.name, notes: entry.notes }));
    return {
      birthDate: profile?.birthDate?.toISOString().slice(0, 10) ?? null,
      sex: profile?.sex ?? 'UNSPECIFIED', bloodType: profile?.bloodType ?? null,
      allergies: named('ALLERGY'), medicalHistory: named('MEDICAL_HISTORY'),
      currentMedications: entries('MEDICATION').map(entry => ({ name: entry.name, notes: entry.notes, startDate: entry.startDate?.toISOString().slice(0,10) ?? null, endDate: entry.endDate?.toISOString().slice(0,10) ?? null })),
      notes: profile?.notes ?? null, version: profile?.version ?? 0,
      createdAt: profile?.createdAt.toISOString() ?? null, updatedAt: profile?.updatedAt.toISOString() ?? null,
    };
  }

  get(principal: Principal): Promise<HealthProfileDto> {
    return database(() => this.auth.readAuthorized(principal, async scope => this.view(await this.profiles.get(scope, principal.userId))));
  }
  async update(principal: Principal, input: unknown): Promise<HealthProfileDto> {
    const change = this.change(input);
    return database(() => this.auth.runAuthorized(principal, async scope => this.view(await this.profiles.update(scope, principal.userId, change))));
  }
}
