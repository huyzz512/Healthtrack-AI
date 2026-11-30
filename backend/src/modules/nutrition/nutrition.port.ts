import { JournalRepository } from '../../common/journals/journal.js';
import type { Meal } from '../../common/journals/journal.js';
export interface FoodValues { foodName: string; portion: number; portionUnit: string; caloriesKcal: number; mealType: Meal }
export abstract class NutritionRepository extends JournalRepository<FoodValues> {}
