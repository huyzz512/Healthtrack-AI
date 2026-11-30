import { HttpException } from '@nestjs/common';

export function resourceError(status: number, code: string): HttpException {
  return new HttpException({ code, message: code.replaceAll('_', ' ').toLowerCase(), details: null }, status);
}

export function invalid(): never { throw resourceError(400, 'VALIDATION_FAILED'); }

export function object(value: unknown, allowed: readonly string[]): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return invalid();
  const result = value as Record<string, unknown>;
  if (Object.keys(result).some(key => !allowed.includes(key))) return invalid();
  return result;
}

export function text(value: unknown, max: number, trim = false): string {
  if (typeof value !== 'string' || value.includes('\0') || /[\uD800-\uDFFF]/u.test(value)) return invalid();
  const result = trim ? value.trim() : value;
  if ([...result].length > max || (trim && result.length === 0)) return invalid();
  return result;
}

export function nullableText(value: unknown, max: number): string | null {
  return value === null || value === undefined ? null : text(value, max);
}

export function member<T extends string>(value: unknown, values: readonly T[]): T {
  if (typeof value !== 'string' || !values.includes(value as T)) return invalid();
  return value as T;
}

export function calendar(value: unknown, today?: string): string | null {
  if (value === null || value === undefined) return null;
  if (typeof value !== 'string' || !/^(?!0000)[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value)) return invalid();
  const date = new Date(`${value}T00:00:00.000Z`);
  if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== value || (today && value > today)) return invalid();
  return value;
}

export function uuid(value: unknown): string {
  if (typeof value !== 'string' || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)) return invalid();
  return value.toLowerCase();
}

export function dateValue(value: string | null): Date | null {
  return value === null ? null : new Date(`${value}T00:00:00.000Z`);
}

export async function database<T>(work: () => Promise<T>): Promise<T> {
  try { return await work(); }
  catch (error) {
    if (error instanceof HttpException) throw error;
    throw resourceError(503, 'DATABASE_UNAVAILABLE');
  }
}
