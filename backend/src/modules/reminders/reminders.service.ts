import { Inject, Injectable } from '@nestjs/common';
import { PageResult } from '../../common/http/private-resource.js';
import { expectedVersion, instant } from '../../common/measurements/measurement.js';
import { database, invalid, member, object, resourceError, uuid } from '../../common/validation/health-input.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { CONFIG_FIELDS, configuration, digest, integer, listQuery } from './reminder-input.js';
import { eligible, scheduleInvalid } from './reminder-time.js';
import { ReminderClock, RemindersRepository } from './reminders.port.js';
import type { Outcome, StoredReminder } from './reminders.port.js';

function view(row: StoredReminder) {
  const { id, type, title, notes, timezone, startDate, endDate, targetAmountMl, status, version } = row;
  const requiresReview = row.scheduleContractVersion !== 1;
  return { id, type, title, notes, timezone, startDate, endDate, targetAmountMl, status, version, requiresReview,
    schedule: requiresReview ? null : row.schedule,
    medication: !requiresReview && type === 'MEDICATION' ? row.medication : null,
    appointment: !requiresReview && type === 'APPOINTMENT' ? row.appointment : null,
    createdAt: row.createdAt.toISOString(), updatedAt: row.updatedAt.toISOString() };
}
function outcomeView(row: Outcome) {
  return { id: row.id, reminderId: row.reminderId, reminderVersion: row.reminderVersion, scheduledAt: row.scheduledAt.toISOString(), status: row.status,
    actedAt: row.actedAt?.toISOString() ?? null, completedAt: row.completedAt?.toISOString() ?? null, createdAt: row.createdAt.toISOString() };
}
@Injectable()
export class RemindersApplicationService {
  constructor(@Inject(AuthApplicationService) private readonly auth: AuthApplicationService,
    @Inject(RemindersRepository) private readonly repo: RemindersRepository, @Inject(ReminderClock) private readonly clock: ReminderClock) {}
  async list(principal: Principal, input: unknown) {
    const query = listQuery(input, 'reminder');
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const result = await this.repo.reminderList(scope, principal.userId, query);
      return new PageResult(result.rows.map(view), { page: query.page, pageSize: query.pageSize, total: result.total });
    }));
  }
  async get(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const row = await this.repo.reminder(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      return view(row);
    }));
  }
  async create(principal: Principal, input: unknown, rawKey: unknown) {
    const key = uuid(rawKey), config = configuration(object(input, ['type', ...CONFIG_FIELDS])), hash = digest(config);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const previous = await this.repo.reminderKey(scope, principal.userId, key);
      if (previous) {
        if (previous.creationDigest !== hash) throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        if (previous.deletedAt) throw resourceError(410, 'RESOURCE_DELETED');
        return view(previous);
      }
      const now = this.clock.now();
      if (config.appointment && instant(config.appointment.scheduledAt) < now) return scheduleInvalid();
      return view(await this.repo.createReminder(scope, principal.userId, config, key, hash, now));
    }));
  }
  async update(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', ...CONFIG_FIELDS]), version = expectedVersion(raw.expectedVersion);
    if (!CONFIG_FIELDS.some(field => Object.hasOwn(raw, field))) return invalid();
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repo.reminder(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      const patch = Object.fromEntries(CONFIG_FIELDS.filter(field => Object.hasOwn(raw, field)).map(field => [field, raw[field]]));
      const reviewed = row.scheduleContractVersion === 1;
      if (!reviewed) {
        const required = ['title', 'timezone', 'schedule', ...(row.type === 'APPOINTMENT' ? ['appointment'] : ['startDate']), ...(row.type === 'WATER' ? ['targetAmountMl'] : row.type === 'MEDICATION' ? ['medication'] : [])];
        if (!required.every(field => Object.hasOwn(patch, field))) throw resourceError(403, 'FORBIDDEN_RESOURCE');
      }
      const config = configuration({ ...(reviewed ? row : {}), ...patch, type: row.type });
      const now = this.clock.now();
      if (config.appointment && (config.appointment.scheduledAt !== row.appointment?.scheduledAt || (config.status === 'ACTIVE' && row.status !== 'ACTIVE') || !reviewed) && instant(config.appointment.scheduledAt) < now) return scheduleInvalid();
      return view(await this.repo.updateReminder(scope, principal.userId, id, version, config, now));
    }));
  }
  async remove(principal: Principal, rawId: unknown, input: unknown): Promise<void> {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repo.reminder(scope, principal.userId, id);
      if (!row) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.deletedAt) return;
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      await this.repo.deleteReminder(scope, principal.userId, id, version, this.clock.now());
    }));
  }
  async report(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['reminderVersion', 'scheduledAt', 'status', 'actedAt']);
    const report = { reminderVersion: integer(raw.reminderVersion, 1, 2147483647, invalid), scheduledAt: instant(raw.scheduledAt),
      status: member(raw.status, ['COMPLETED', 'SKIPPED', 'MISSED'] as const), actedAt: instant(raw.actedAt) };
    const hash = digest({ ...report, scheduledAt: report.scheduledAt.toISOString(), actedAt: report.actedAt.toISOString() });
    return database(() => this.auth.runAuthorized(principal, async scope => {
      // Include soft-deleted owned parents for genuine delayed reports/replays.
      const parent = await this.repo.reminder(scope, principal.userId, id);
      if (!parent) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      const previous = await this.repo.outcome(scope, principal.userId, id, report.scheduledAt);
      if (previous) {
        if (!previous.actionDigest) throw resourceError(409, 'VERSION_CONFLICT');
        if (previous.actionDigest !== hash) throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return outcomeView(previous);
      }
      const revision = await this.repo.revision(scope, principal.userId, id, report.reminderVersion);
      const now = this.clock.now();
      if (report.actedAt > now || report.scheduledAt > report.actedAt || !revision || !eligible(revision, report.scheduledAt)) return scheduleInvalid();
      return outcomeView(await this.repo.createOutcome(scope, principal.userId, id, report, hash, now));
    }));
  }
  async history(principal: Principal, input: unknown) {
    const query = listQuery(input, 'outcome');
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const result = await this.repo.outcomeList(scope, principal.userId, query);
      return new PageResult(result.rows.map(outcomeView), { page: query.page, pageSize: query.pageSize, total: result.total });
    }));
  }
}
