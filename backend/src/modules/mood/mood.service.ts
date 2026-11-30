import { Inject, Injectable } from '@nestjs/common';
import { JournalClock, JournalService, MOODS, day, dayWindow, domainError, metadata, requireDay, zone } from '../../common/journals/journal.js';
import type { JournalRow, Mood } from '../../common/journals/journal.js';
import { database, member, object, resourceError, text } from '../../common/validation/health-input.js';
import { localTime } from '../../common/time/local-day.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { MoodRepository } from './mood.port.js';
import type { MoodValues } from './mood.port.js';

function view(row: JournalRow<MoodValues>) { return { ...metadata(row), ...row.values, recordedAt: row.eventAt.toISOString() }; }
@Injectable()
export class MoodApplicationService extends JournalService<MoodValues, ReturnType<typeof view>> {
  protected readonly kind = 'mood';
  protected readonly fields = ['mood', 'note'];
  protected readonly eventField = 'recordedAt';
  constructor(@Inject(AuthApplicationService) auth: AuthApplicationService, @Inject(MoodRepository) repo: MoodRepository, @Inject(JournalClock) clock: JournalClock) { super(auth, repo, clock); }
  protected view = view;
  protected parse(raw: Record<string, unknown>): MoodValues {
    return { mood: member(raw.mood, MOODS), note: raw.note === null || raw.note === undefined ? null : text(raw.note, 1000).trim() || null };
  }
  async trends(principal: Principal, input: unknown) {
    const raw = object(input, ['startDate', 'endDate', 'timezone']);
    const startDate = day(raw.startDate), endDate = day(raw.endDate), timezone = zone(raw.timezone, 'mood');
    const start = Date.parse(`${startDate}T00:00:00Z`), end = Date.parse(`${endDate}T00:00:00Z`);
    if (end < start || (end - start) / 86400000 >= 31) return domainError('mood');
    const days = Array.from({ length: (end - start) / 86400000 + 1 }, (_, i) => {
      const date = new Date(start + i * 86400000).toISOString().slice(0, 10); requireDay(date, timezone, 'mood');
      return { date, entryCount: 0, counts: { HAPPY: 0, NORMAL: 0, SAD: 0, STRESSED: 0, ANXIOUS: 0 }, latestMood: null as Mood | null, latestRecordedAt: null as string | null };
    });
    return database(() => this.auth.runAuthorized(principal, async scope => {
      let entryCount = 0;
      await this.repo.scan(scope, principal.userId, { page: 1, pageSize: 100, date: null, timezone, category: null, ...dayWindow(startDate, endDate) }, row => {
        const localDate = localTime(row.eventAt, timezone).date;
        const item = days.find(d => d.date === localDate); if (!item) return;
        if (!MOODS.includes(row.values.mood)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
        item.entryCount++; item.counts[row.values.mood]++; entryCount++;
        // Repositories scan event time/id descending, so the first is latest.
        if (item.latestMood === null) { item.latestMood = row.values.mood; item.latestRecordedAt = row.eventAt.toISOString(); }
      });
      if (!Number.isSafeInteger(entryCount)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
      return { startDate, endDate, timezone, entryCount, days };
    }));
  }
}
