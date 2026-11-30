import { Inject, Injectable } from '@nestjs/common';
import { JournalClock, JournalService, MEALS, day, dayWindow, domainError, metadata, requireDay, zone } from '../../common/journals/journal.js';
import type { JournalRow } from '../../common/journals/journal.js';
import { decimalInput, decimalOutput, hundredths } from '../../common/journals/decimal.js';
import { database, invalid, member, object, resourceError, text } from '../../common/validation/health-input.js';
import { localTime } from '../../common/time/local-day.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { NutritionRepository } from './nutrition.port.js';
import type { FoodValues } from './nutrition.port.js';

function view(row: JournalRow<FoodValues>) {
  if (!Number.isFinite(row.values.portion) || !Number.isFinite(row.values.caloriesKcal)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
  return { ...metadata(row), ...row.values, consumedAt: row.eventAt.toISOString() };
}
@Injectable()
export class NutritionApplicationService extends JournalService<FoodValues, ReturnType<typeof view>> {
  protected readonly kind = 'food';
  protected readonly fields = ['foodName', 'portion', 'portionUnit', 'caloriesKcal', 'mealType'];
  protected readonly eventField = 'consumedAt';
  constructor(@Inject(AuthApplicationService) auth: AuthApplicationService, @Inject(NutritionRepository) repo: NutritionRepository, @Inject(JournalClock) clock: JournalClock) { super(auth, repo, clock); }
  protected view = view;
  protected parse(raw: Record<string, unknown>): FoodValues {
    if (typeof raw.portionUnit !== 'string') return invalid();
    if (!['G', 'ML', 'SERVING'].includes(raw.portionUnit)) return domainError('food');
    return { foodName: text(raw.foodName, 150, true), portion: decimalInput(raw.portion, true), portionUnit: raw.portionUnit,
      caloriesKcal: decimalInput(raw.caloriesKcal, false), mealType: member(raw.mealType, MEALS) };
  }
  async summary(principal: Principal, input: unknown) {
    const raw = object(input, ['date', 'timezone']), date = day(raw.date), timezone = zone(raw.timezone, 'food');
    requireDay(date, timezone, 'food');
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const sums = MEALS.map(mealType => ({ mealType, sum: 0n, entryCount: 0 }));
      await this.repo.scan(scope, principal.userId, { page: 1, pageSize: 100, date, timezone, category: null, ...dayWindow(date) }, row => {
        if (localTime(row.eventAt, timezone).date !== date) return;
        const cents = hundredths(String(row.values.caloriesKcal));
        if (cents < 0n) throw resourceError(503, 'DATABASE_UNAVAILABLE');
        const meal = sums.find(item => item.mealType === row.values.mealType);
        if (!meal) throw resourceError(503, 'DATABASE_UNAVAILABLE'); meal.sum += cents; meal.entryCount++;
      });
      const entryCount = sums.reduce((sum, item) => sum + item.entryCount, 0);
      if (!Number.isSafeInteger(entryCount)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
      return { date, timezone, totalCaloriesKcal: decimalOutput(sums.reduce((sum, item) => sum + item.sum, 0n)), entryCount,
        meals: sums.map(item => ({ mealType: item.mealType, caloriesKcal: decimalOutput(item.sum), entryCount: item.entryCount })) };
    }));
  }
}
