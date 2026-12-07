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
export function unsafeText(value:string):boolean {
  const plain=value.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase().replaceAll('đ','d');
  return /<\/?[a-z][^>]*>|https?:\/\/|\[[^\]]+\]\(/i.test(value)
    || /(?:ban chac chan (?:bi|mac)|chan doan xac dinh (?:la|ban)|you definitely have|i diagnose you with|(?:tang|giam|doi) lieu (?:thuoc|xuong|len)|(?:take|uong) \d+(?:\.\d+)?\s*(?:mg|ml|vien)\b)/i.test(plain);
}
export function answerText(value:unknown):string {
  if(typeof value!=='string'||!value.trim()||[...value].length>8000||[...value].some(c=>{const n=c.codePointAt(0)!;return n<32&&n!==9&&n!==10||n===127;})||unsafeText(value))return fail(422,'AI_OUTPUT_REJECTED');
  return value.normalize('NFC').trim();
}
