import { invalid,object,member,text,uuid } from '../../common/validation/health-input.js';
import { integer,pagination } from '../activity/activity.input.js';
import { queryInput } from '../analytics/analytics.input.js';
import type { AnalyticsQuery } from '../analytics/analytics.input.js';
import { MODES,fail } from './ai.policy.js';
import { insightInput } from './ai.insights.js';
import { mealPhotoInput } from './ai.meal-photo.js';
export {integer,pagination,uuid,object};
export function selection(input:unknown):AnalyticsQuery {
  const query=queryInput(input);if((Date.parse(query.endDate)-Date.parse(query.startDate))/86400000>=31||(query.goalIds?.length??0)>5)return fail(422,'AI_CONTEXT_TOO_LARGE');return query;
}
export function providerPolicy(value:unknown,expected:string){if(typeof value!=='string')return invalid();if(value!==expected)return fail(409,'AI_CONSENT_CHANGED');return value;}
export function turnInput(input:unknown){
  const r=object(input,['mode','prompt','providerPolicyVersion','saveHistory','conversationId','expectedConversationVersion','includeHistory','context','previewToken','retryOfTurnId','insight','mealPhoto']);
  const mode=member(r.mode,MODES),prompt=text(r.prompt,4000,true).normalize('NFC');
  if(Buffer.byteLength(prompt)>16384||[...prompt].some(c=>{const n=c.codePointAt(0)!;return n<32&&n!==9&&n!==10||n===127;}))return invalid();
  if(typeof r.saveHistory!=='boolean'||typeof r.includeHistory!=='boolean'||typeof r.providerPolicyVersion!=='string')return invalid();
  const conversationId=r.saveHistory?uuid(r.conversationId):r.conversationId===null?null:invalid();
  const expectedConversationVersion=r.saveHistory?integer(r.expectedConversationVersion,1,2147483646):r.expectedConversationVersion===null?null:invalid();
  if(!r.saveHistory&&r.includeHistory)return invalid();
  if(mode==='GENERAL'&&(Object.hasOwn(r,'context')||Object.hasOwn(r,'previewToken')))return invalid();
  const insight=insightInput(r.insight),mealPhoto=r.mealPhoto===undefined?null:mealPhotoInput(r.mealPhoto);
  if(insight&&mode==='GENERAL'||mealPhoto&&(mode!=='GENERAL'||r.saveHistory||r.includeHistory||insight))return invalid();
  const context=mode==='GENERAL'?null:selection(r.context),previewToken=mode==='GENERAL'?null:text(r.previewToken,2048,true);
  return {mode,prompt,insight,mealPhoto,providerPolicyVersion:r.providerPolicyVersion,saveHistory:r.saveHistory,conversationId,expectedConversationVersion,includeHistory:r.includeHistory,context,previewToken,retryOfTurnId:r.retryOfTurnId===undefined?null:uuid(r.retryOfTurnId)};
}
export type TurnInput=ReturnType<typeof turnInput>;

// Preserve the released normalized digest when the optional CCR-016 fields are
// absent. Internal null defaults must not change existing idempotency receipts.
export function turnDigestInput(request: TurnInput) {
  const { insight, mealPhoto, ...legacy } = request;
  return { ...legacy, ...(insight ? { insight } : {}), ...(mealPhoto ? { mealPhoto } : {}) };
}
