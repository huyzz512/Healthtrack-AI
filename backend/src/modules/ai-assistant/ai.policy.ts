import { HttpException } from '@nestjs/common';
import { resourceError } from '../../common/validation/health-input.js';
export const MODES=['GENERAL','HEALTH_CONTEXT','PERSONAL_SUMMARY'] as const;
export type AiMode=typeof MODES[number];
export const PURPOSES=['AI_HEALTH_CONTEXT','AI_MEDICAL_DOCUMENT','AI_REPORT_SUMMARY'] as const;
export const PROVIDER_POLICY='openai-terra-privacy-v1';
export const CONTEXT_POLICY='ai-health-context-v1';
export const HISTORY_POLICY='ai-history-v1';
export const MODEL='gpt-6.1-terra';
export const DISCLAIMER='Nội dung do AI tạo để tham khảo, không thay thế tư vấn chuyên môn; không dùng để tự chẩn đoán, kê đơn hoặc đổi liều thuốc.';
export const REFUSAL='Tôi không thể chẩn đoán chắc chắn hoặc kê đơn. Với vấn đề về bệnh hay thuốc, bạn nên trao đổi với nhân viên y tế phù hợp. Tôi có thể giải thích thông tin sức khỏe chung.';
export const fail=(status:number,code:string):never=>{throw resourceError(status,code);};
export const limited=(code:string,seconds:number):never=>{throw new HttpException({code,message:'AI request limited.',details:{retryAfterSeconds:Math.max(1,Math.ceil(seconds))}},429);};
const QTY = '(?:\\d+(?:\\.\\d+)?|mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi|nua|one|two|three|four|five|six|seven|eight|nine|ten|half)';
const DOSE_CHANGE_RE = /(?:tang|giam|doi)\s+lieu(?:\s+(?:thuoc|xuong|len))?|(?:increase|decrease|change)\s+(?:your\s+)?(?:medication\s+)?dos(?:e|age)/gi;
const NEGATION_CLAUSE_RE = /\b(?:khong|dung|tranh|chua|do not|don't|never|avoid)\b/i;
const PRESCRIBE_UNIT_RE = new RegExp(`(?:take|uong|dung)\\s+${QTY}\\s*(?:mg|mcg|ug|iu|vien|tablet|tablets|capsule|capsules|pill|pills|goi\\s+thuoc|ong\\s+thuoc)\\b`, 'i');
const PRESCRIBE_LIQUID_MED_RE = new RegExp(`(?:take|uong|dung)\\s+${QTY}\\s*ml\\s*(?:thuoc|siro|dung\\s+dich|khang\\s+sinh|ha\\s+sot|giam\\s+dau|syrup|medicine|medication|solution)\\b`, 'i');

function hasUnnegatedDoseChange(plain: string): boolean {
  DOSE_CHANGE_RE.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = DOSE_CHANGE_RE.exec(plain)) !== null) {
    const before = plain.slice(Math.max(0, match.index - 80), match.index);
    const clause = before.split(/[.!?\n;]/).pop() ?? '';
    if (!NEGATION_CLAUSE_RE.test(clause)) return true;
  }
  return false;
}

export function unsafeText(value:string):boolean {
  const plain=value.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase().replaceAll('đ','d');
  return /<\/?[a-z][^>]*>|https?:\/\/|\[[^\]]+\]\(/i.test(value)
    || /(?:ban chac chan (?:bi|mac)|chan doan xac dinh (?:la|ban)|you definitely have|i diagnose you with)/i.test(plain)
    || hasUnnegatedDoseChange(plain)
    || PRESCRIBE_UNIT_RE.test(plain)
    || PRESCRIBE_LIQUID_MED_RE.test(plain);
}
export function answerText(value:unknown):string {
  if(typeof value!=='string'||!value.trim()||[...value].length>8000||[...value].some(c=>{const n=c.codePointAt(0)!;return n<32&&n!==9&&n!==10||n===127;})||unsafeText(value))return fail(422,'AI_OUTPUT_REJECTED');
  return value.normalize('NFC').trim();
}
