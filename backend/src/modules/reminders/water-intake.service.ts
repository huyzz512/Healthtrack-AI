import { Inject, Injectable } from '@nestjs/common';
import { PageResult } from '../../common/http/private-resource.js';
import { expectedVersion, instant } from '../../common/measurements/measurement.js';
import { calendar, database, invalid, object, resourceError, uuid } from '../../common/validation/health-input.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { digest, integer, listQuery, waterInvalid } from './reminder-input.js';
import { sameTimezone } from '../../common/time/local-day.js';
import { timezone } from './reminder-time.js';
import { ReminderClock, RemindersRepository } from './reminders.port.js';
import type { StoredWater } from './reminders.port.js';

function view(row: StoredWater) { return { id: row.id, amountMl: row.amountMl, consumedAt: row.consumedAt.toISOString(), version: row.version, createdAt: row.createdAt.toISOString(), updatedAt: row.updatedAt.toISOString() }; }
@Injectable()
export class WaterIntakeApplicationService {
  constructor(@Inject(AuthApplicationService) private readonly auth: AuthApplicationService,
    @Inject(RemindersRepository) private readonly repo: RemindersRepository, @Inject(ReminderClock) private readonly clock: ReminderClock) {}
  async list(principal: Principal, input: unknown) {
    const query = listQuery(input, 'water');
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const result = await this.repo.waterList(scope, principal.userId, query);
      return new PageResult(result.rows.map(view), { page: query.page, pageSize: query.pageSize, total: result.total });
    }));
  }
  async get(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const row = await this.repo.water(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      return view(row);
    }));
  }
  async create(principal: Principal, input: unknown, rawKey: unknown) {
    const key = uuid(rawKey), raw = object(input, ['amountMl', 'consumedAt']);
    const amountMl = integer(raw.amountMl, 1, 2147483647, waterInvalid), consumedAt = instant(raw.consumedAt), hash = digest({ amountMl, consumedAt: consumedAt.toISOString() });
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const previous = await this.repo.waterKey(scope, principal.userId, key);
      if (previous) {
        if (previous.creationDigest !== hash) throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        if (previous.deletedAt) throw resourceError(410, 'RESOURCE_DELETED');
        return view(previous);
      }
      const now = this.clock.now();
      if (consumedAt > now) return waterInvalid();
      return view(await this.repo.createWater(scope, principal.userId, amountMl, consumedAt, key, hash, now));
    }));
  }
  async update(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'amountMl', 'consumedAt']), version = expectedVersion(raw.expectedVersion);
    if (!Object.hasOwn(raw, 'amountMl') && !Object.hasOwn(raw, 'consumedAt')) return invalid();
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repo.water(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      const amountMl = Object.hasOwn(raw, 'amountMl') ? integer(raw.amountMl, 1, 2147483647, waterInvalid) : row.amountMl;
      const consumedAt = Object.hasOwn(raw, 'consumedAt') ? instant(raw.consumedAt) : row.consumedAt, now = this.clock.now();
      if (consumedAt > now) return waterInvalid();
      return view(await this.repo.updateWater(scope, principal.userId, id, version, amountMl, consumedAt, now));
    }));
  }
  async remove(principal: Principal, rawId: unknown, input: unknown): Promise<void> {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repo.water(scope, principal.userId, id);
      if (!row) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.deletedAt) return;
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      await this.repo.deleteWater(scope, principal.userId, id, version, this.clock.now());
    }));
  }
  async summary(principal: Principal, input: unknown) {
    const raw = object(input, ['date', 'timezone', 'reminderId']), date = calendar(raw.date);
    if (!date || typeof raw.timezone !== 'string') return invalid();
    const zone = timezone(raw.timezone), reminderId = raw.reminderId === undefined ? null : uuid(raw.reminderId);
    // Hold the account lock so cursor batches and the selected target observe
    // one consistent account state while concurrent edits wait.
    return database(() => this.auth.runAuthorized(principal, async scope => {
      let targetAmountMl: number | null = null, targetVersion: number | null = null;
      if (reminderId) {
        const reminder = await this.repo.reminder(scope, principal.userId, reminderId);
        if (!reminder || reminder.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
        if (reminder.type !== 'WATER' || reminder.scheduleContractVersion !== 1) throw resourceError(403, 'FORBIDDEN_RESOURCE');
        if (!sameTimezone(zone, reminder.timezone)) return invalid();
        targetAmountMl = reminder.targetAmountMl; targetVersion = reminder.version;
      }
      const result = await this.repo.waterTotal(scope, principal.userId, date, zone);
      if (!result.exists) return waterInvalid();
      const totalAmountMl = Number(result.total), entryCount = Number(result.count);
      if (!Number.isSafeInteger(totalAmountMl) || !Number.isSafeInteger(entryCount)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
      return { date, timezone: zone, totalAmountMl, entryCount, reminderId, targetAmountMl, targetVersion };
    }));
  }
}
