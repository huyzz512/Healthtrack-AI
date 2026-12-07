import { Inject, Injectable } from '@nestjs/common';
import { MeasurementApplicationService, MeasurementClock, metricInvalid, reading } from '../../common/measurements/measurement.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import { VitalSignsRepository, VITAL_LIMITS } from './vital-signs.port.js';
import type { VitalValues } from './vital-signs.port.js';

@Injectable()
export class VitalSignsApplicationService extends MeasurementApplicationService<VitalValues> {
  protected readonly fields = Object.keys(VITAL_LIMITS);
  protected override readonly vital = true;
  constructor(@Inject(AuthApplicationService) auth: AuthApplicationService, @Inject(VitalSignsRepository) repository: VitalSignsRepository, @Inject(MeasurementClock) clock: MeasurementClock) { super(auth, repository, clock); }
  // Internal application interface. Caller owns an account-locked transaction
  // and validates the active account; the repository enforces source ownership.
  alertSource(scope: object, owner: string, id: string) { return this.repository.find(scope, owner, id); }
  protected values(raw: Record<string, unknown>, current?: VitalValues): VitalValues {
    const result = {} as VitalValues;
    for (const field of this.fields as (keyof VitalValues)[]) {
      const value = Object.hasOwn(raw, field) ? raw[field] : current?.[field] ?? null;
      const [minimum, maximum, integer] = VITAL_LIMITS[field];
      result[field] = value === null ? null : reading(value, minimum, maximum, integer);
    }
    if (Object.values(result).every(value => value === null)) return metricInvalid();
    const { systolicMmHg, diastolicMmHg } = result;
    if ((systolicMmHg === null) !== (diastolicMmHg === null) || (systolicMmHg !== null && diastolicMmHg !== null && systolicMmHg <= diastolicMmHg)) return metricInvalid();
    return result;
  }
}
