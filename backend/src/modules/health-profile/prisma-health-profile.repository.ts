import { Injectable } from '@nestjs/common';
import { dateValue, resourceError } from '../../common/validation/health-input.js';
import type { Prisma } from '../../generated/prisma/client.js';
import { HealthProfileRepository } from './health-profile.port.js';
import type { EntryKind, MedicationEntry, ProfileChange, StoredProfile } from './health-profile.port.js';

@Injectable()
export class PrismaHealthProfileRepository extends HealthProfileRepository {
  get(scope: object, userId: string): Promise<StoredProfile | null> {
    return (scope as Prisma.TransactionClient).healthProfile.findUnique({ where: { userId }, include: { entries: { orderBy: { position: 'asc' } } } });
  }
  async update(scope: object, userId: string, change: ProfileChange): Promise<StoredProfile> {
    const db = scope as Prisma.TransactionClient;
    const existing = await db.healthProfile.findUnique({ where: { userId }, select: { id: true, version: true } });
    if ((existing?.version ?? 0) !== change.expectedVersion) throw resourceError(409, 'VERSION_CONFLICT');
    const scalars = {
      ...(change.birthDate !== undefined ? { birthDate: dateValue(change.birthDate) } : {}),
      ...(change.sex !== undefined ? { sex: change.sex } : {}),
      ...(change.bloodType !== undefined ? { bloodType: change.bloodType } : {}),
      ...(change.notes !== undefined ? { notes: change.notes } : {}),
    };
    let id: string;
    if (!existing) {
      id = (await db.healthProfile.create({ data: { userId, ...scalars, version: 1 } })).id;
    } else {
      const updated = await db.healthProfile.updateMany({ where: { userId, version: change.expectedVersion }, data: { ...scalars, version: { increment: 1 } } });
      if (updated.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
      id = existing.id;
    }
    const groups = [['allergies', 'ALLERGY'], ['medicalHistory', 'MEDICAL_HISTORY'], ['currentMedications', 'MEDICATION']] as const;
    for (const [field, kind] of groups) {
      const values = change[field];
      if (values === undefined) continue;
      await db.healthProfileEntry.deleteMany({ where: { profileId: id, kind } });
      if (values.length) await db.healthProfileEntry.createMany({ data: values.map((entry, position) => ({
        profileId: id, kind: kind as EntryKind, position, name: entry.name, notes: entry.notes,
        startDate: kind === 'MEDICATION' ? dateValue((entry as MedicationEntry).startDate) : null,
        endDate: kind === 'MEDICATION' ? dateValue((entry as MedicationEntry).endDate) : null,
      })) });
    }
    return (await this.get(scope, userId))!;
  }
}
