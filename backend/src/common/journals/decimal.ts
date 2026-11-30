import { invalid, resourceError } from '../validation/health-input.js';
import { domainError } from './journal.js';

// Decimal spelling, not binary multiplication, defines accepted precision.
export function hundredths(value: string): bigint {
  if (!/^-?[0-9]+(?:\.[0-9]{1,2})?$/.test(value)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
  const negative = value.startsWith('-'), [whole, fraction = ''] = (negative ? value.slice(1) : value).split('.');
  return (BigInt(whole!) * 100n + BigInt(fraction.padEnd(2, '0'))) * (negative ? -1n : 1n);
}
export function decimalInput(value: unknown, positive: boolean): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) return invalid();
  if (value < (positive ? 0.01 : 0) || value > 99999999.99) return domainError('food');
  if (!/^[0-9]+(?:\.[0-9]{1,2})?$/.test(String(value))) return invalid();
  return value === 0 ? 0 : value;
}
export function decimalOutput(value: bigint): number {
  if (value < 0n || value > BigInt(Number.MAX_SAFE_INTEGER)) throw resourceError(503, 'DATABASE_UNAVAILABLE');
  const result = Number(`${value / 100n}.${String(value % 100n).padStart(2, '0')}`);
  if (hundredths(String(result)) !== value) throw resourceError(503, 'DATABASE_UNAVAILABLE');
  return result;
}
