import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { Prisma } from '../../generated/prisma/client.js';
import type { WorkoutSession, ActivityGoal, ExerciseRecommendation, ActivityGoalRevision } from '../../generated/prisma/client.js';
import { ActivityRepository } from './activity.port.js';
import type { ActivityRecords, Workout, Goal, Suggestion, Revision } from './activity.port.js';
import type { SourcePolicy, GoalConfig } from './activity.input.js';
import { conflict, digest, error, LIMIT, nsNow } from './activity.input.js';
const json = (value: unknown) => value as Prisma.InputJsonValue;
const optionalJson = (value: unknown) => value === null ? Prisma.DbNull : json(value);
const date = (value: string) => new Date(`${value}T00:00:00Z`);
function workout(row: WorkoutSession, startNs = nsNow(row.startedAt), endNs = row.endedAt ? nsNow(row.endedAt) : null): Workout {
  return {
    ...row,
    distanceMeters: row.distanceMeters?.toNumber() ?? null,
    caloriesBurnedKcal: row.caloriesBurnedKcal?.toNumber() ?? null,
    startNs,
    endNs
  };
}
function goal(row: ActivityGoal): Goal {
  return {
    ...row,
    targetValue: row.targetValue.toNumber(),
    sourcePolicy: row.sourcePolicy as SourcePolicy | null,
    startDate: row.startDate.toISOString().slice(0, 10),
    endDate: row.endDate?.toISOString().slice(0, 10) ?? null
  };
}
function suggestion(row: ExerciseRecommendation): Suggestion { return { ...row, choice: row.choice as Record<string, unknown> | null }; }
function revision(row: ActivityGoalRevision): Revision {
  return {
    ...row,
    effectiveDate: row.effectiveDate.toISOString().slice(0, 10),
    configuration: row.configuration as unknown as GoalConfig
  };
}
@Injectable()
export class PrismaActivityRepository extends ActivityRepository {
  constructor(
    @Inject(ConfigService)
    private readonly config: ConfigService) { super(); }
  in(scope: object): ActivityRecords {
    const db = scope as Prisma.TransactionClient;
    const tableName = () => {
      const schema = new URL(this.config.getOrThrow<string>('DATABASE_URL')).searchParams.get('schema') ?? 'public';
      if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(schema))
        return error();
      return Prisma.raw(`"${schema}"."workout_sessions"`);
    };
    const precise = async (row: WorkoutSession) => {
      const times = await db.$queryRaw<{
        start_ns: string;
        end_ns: string | null;
      }[]>(Prisma.sql`SELECT (extract(epoch FROM "startedAt")*1000000000)::numeric(30,0)::text AS start_ns, (extract(epoch FROM "endedAt")*1000000000)::numeric(30,0)::text AS end_ns FROM ${tableName()} WHERE id=${row.id}::uuid AND "userId"=${row.userId}::uuid`);
      return workout(row, BigInt(times[0]!.start_ns), times[0]!.end_ns === null ? null : BigInt(times[0]!.end_ns));
    };
    return {
      async activeManagedGoals(owner) {
        const where = { userId: owner, contractVersion: 1, status: 'ACTIVE' };
        const [rows, total] = await Promise.all([
          db.activityGoal.findMany({ where, orderBy: [{ createdAt: 'desc' }, { id: 'desc' }], take: 10, select: { id: true } }),
          db.activityGoal.count({ where })
        ]);
        return { ids: rows.map(row => row.id), total };
      },
      async workout(owner, id) {
        const row = await db.workoutSession.findFirst({ where: { id, userId: owner } });
        return row ? precise(row) : null;
      },
      async workoutByKey(owner, key) {
        const row = await db.workoutSession.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
        return row ? precise(row) : null;
      },
      async workouts(owner, query) {
        const where = {
          userId: owner,
          deletedAt: null,
          ...(query.sourceType ? { sourceType: query.sourceType as WorkoutSession['sourceType'] } : {}),
          ...(query.activityType ? { activityType: query.activityType } : {}),
          startedAt: { ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) }
        };
        const [rows, total] = await Promise.all([
          db.workoutSession.findMany({
            where,
            orderBy: [{ startedAt: 'desc' }, { id: 'desc' }],
            skip: (query.page - 1) * query.pageSize,
            take: query.pageSize
          }),
          db.workoutSession.count({ where })
        ]);
        return { rows: rows.map(row => workout(row)), total };
      },
      scan: async (owner, query) => {
        // Namespace comes from configured datasource, never a request parameter.
        const schema = new URL(this.config.getOrThrow<string>('DATABASE_URL')).searchParams.get('schema') ?? 'public';
        if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(schema))
          return error();
        const table = Prisma.raw(`"${schema}"."workout_sessions"`), result: Workout[] = [];
        let cursor: string | null = null;
        const filter = Prisma.sql`"userId"=${owner}::uuid AND "deletedAt" IS NULL
          AND (extract(epoch FROM "startedAt")*1000000000)<${query.to.toString()}::numeric
          AND ${query.overlap ? Prisma.sql`("endedAt" IS NULL OR (extract(epoch FROM "endedAt")*1000000000)>${query.from.toString()}::numeric)` : Prisma.sql`(extract(epoch FROM "startedAt")*1000000000)>=${query.from.toString()}::numeric`}
          ${query.sourceType ? Prisma.sql`AND "sourceType"::text=${query.sourceType}` : Prisma.empty}
          ${query.activityType ? Prisma.sql`AND "activityType"=${query.activityType}` : Prisma.empty}`;
        const count = await db.$queryRaw<{
          count: bigint;
        }[]>(Prisma.sql`SELECT count(*) AS count FROM ${table} WHERE ${filter}`);
        if (count[0]!.count > BigInt(LIMIT))
          return error('ACTIVITY_QUERY_LIMIT_EXCEEDED');
        for (; ;) {
          const rows: (WorkoutSession & {
            start_ns: string;
            end_ns: string | null;
          })[] = await db.$queryRaw<(WorkoutSession & {
            start_ns: string;
            end_ns: string | null;
          })[]>(Prisma.sql`
            SELECT w.*, (extract(epoch FROM "startedAt")*1000000000)::numeric(30,0)::text AS start_ns,
              (extract(epoch FROM "endedAt")*1000000000)::numeric(30,0)::text AS end_ns
            FROM ${table} w WHERE ${filter}
              ${cursor ? Prisma.sql`AND id>${cursor}::uuid` : Prisma.empty}
            ORDER BY id LIMIT 500`);
          for (const row of rows) {
            if (result.length >= LIMIT)
              return error('ACTIVITY_QUERY_LIMIT_EXCEEDED');
            result.push(workout(row, BigInt(row.start_ns), row.end_ns === null ? null : BigInt(row.end_ns)));
          }
          if (rows.length < 500)
            return result;
          cursor = rows.at(-1)!.id;
        }
      },
      async saveWorkout(value, timeChanged) {
        const { startNs: _start, endNs: _end, ...raw } = value;
        void _start;
        void _end;
        const data = { ...raw, sourceType: value.sourceType as WorkoutSession['sourceType'] };
        if (value.version === 1) {
          await db.workoutSession.create({ data });
          return;
        }
        const { createdAt: _created, ...update } = data;
        void _created;
        if (!timeChanged) {
          delete (update as Partial<typeof update>).startedAt;
          delete (update as Partial<typeof update>).endedAt;
        }
        const result = await db.workoutSession.updateMany({ where: { id: value.id, userId: value.userId, version: value.version - 1 }, data: update });
        if (result.count !== 1)
          conflict();
      },
      async goal(owner, id) {
        const row = await db.activityGoal.findFirst({ where: { id, userId: owner } });
        return row ? goal(row) : null;
      },
      async goalByKey(owner, key) {
        const row = await db.activityGoal.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
        return row ? goal(row) : null;
      },
      async goals(owner, page, pageSize, type, status) {
        const where = {
          userId: owner,
          ...(type ? { type: type as ActivityGoal['type'] } : {}),
          ...(status ? { status } : {})
        };
        const [rows, total] = await Promise.all([
          db.activityGoal.findMany({
            where,
            orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
            skip: (page - 1) * pageSize,
            take: pageSize
          }),
          db.activityGoal.count({ where })
        ]);
        return { rows: rows.map(goal), total };
      },
      async overlappingGoals(value, owner) {
        const rows = await db.activityGoal.findMany({
          where: {
            userId: owner,
            contractVersion: 1,
            type: value.type,
            period: value.period,
            timezone: value.timezone,
            status: { in: ['ACTIVE', 'PAUSED'] },
            ...(value.endDate ? { startDate: { lte: date(value.endDate) } } : {}),
            OR: [{ endDate: null }, { endDate: { gte: date(value.startDate) } }]
          }
        });
        return rows.some(row => digest(row.sourcePolicy) === digest(value.source));
      },
      async saveGoal(value) {
        const data = {
          ...value,
          type: value.type as ActivityGoal['type'],
          period: value.period as ActivityGoal['period'],
          sourcePolicy: optionalJson(value.sourcePolicy),
          startDate: date(value.startDate),
          endDate: value.endDate ? date(value.endDate) : null
        };
        if (value.version === 1) {
          await db.activityGoal.create({ data });
          return;
        }
        const { createdAt: _created, ...update } = data;
        void _created;
        const result = await db.activityGoal.updateMany({ where: { id: value.id, userId: value.userId, version: value.version - 1 }, data: update });
        if (result.count !== 1)
          conflict();
      },
      async appendRevision(value) {
        await db.activityGoalRevision.create({
          data: { ...value, effectiveDate: date(value.effectiveDate), configuration: json(value.configuration) }
        });
      },
      async revisions(owner, id, page, pageSize) {
        const where = { userId: owner, goalId: id };
        const [rows, total] = await Promise.all([
          db.activityGoalRevision.findMany({ where, orderBy: { version: 'desc' }, skip: (page - 1) * pageSize, take: pageSize }),
          db.activityGoalRevision.count({ where })
        ]);
        return { rows: rows.map(revision), total };
      },
      async effectiveRevision(owner, id, anchor) {
        const row = await db.activityGoalRevision.findFirst({
          where: { userId: owner, goalId: id, effectiveDate: { lte: date(anchor) } },
          orderBy: { version: 'desc' }
        });
        return row ? revision(row) : null;
      },
      async suggestion(owner, id) {
        const row = await db.exerciseRecommendation.findFirst({ where: { userId: owner, id } });
        return row ? suggestion(row) : null;
      },
      async suggestionByKey(owner, key) {
        const row = await db.exerciseRecommendation.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
        return row ? suggestion(row) : null;
      },
      async suggestions(owner, page, pageSize, status) {
        const where = { userId: owner, ...(status ? { status: status as ExerciseRecommendation['status'] } : {}) };
        const [rows, total] = await Promise.all([
          db.exerciseRecommendation.findMany({
            where,
            orderBy: [{ generatedAt: 'desc' }, { id: 'desc' }],
            skip: (page - 1) * pageSize,
            take: pageSize
          }),
          db.exerciseRecommendation.count({ where })
        ]);
        return { rows: rows.map(suggestion), total };
      },
      async saveSuggestion(value) {
        if (value.version === 1) {
          await db.exerciseRecommendation.create({
            data: {
              ...value,
              status: value.status as ExerciseRecommendation['status'],
              choice: optionalJson(value.choice)
            }
          });
          return;
        }
        const result = await db.exerciseRecommendation.updateMany({
          where: { id: value.id, userId: value.userId, version: value.version - 1 },
          data: {
            version: value.version,
            status: value.status as ExerciseRecommendation['status'],
            updatedAt: value.updatedAt
          }
        });
        if (result.count !== 1)
          conflict();
      },
    };
  }
}
