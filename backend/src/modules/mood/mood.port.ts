import { JournalRepository } from '../../common/journals/journal.js';
import type { Mood } from '../../common/journals/journal.js';
export interface MoodValues { mood: Mood; note: string | null }
export abstract class MoodRepository extends JournalRepository<MoodValues> {}
