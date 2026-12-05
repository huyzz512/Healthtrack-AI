import { readFile } from 'node:fs/promises';
const f=JSON.parse(await readFile(new URL('./fixtures/phase6-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const contract=await readFile(new URL('../../docs/governance/contract-changes/CCR-008-health-connect-sync.md',import.meta.url),'utf8');
const integration=await readFile(new URL('../../docs/api/integration-contract.md',import.meta.url),'utf8');
const schemas=api.components.schemas;
function properties(name){const s=schemas[name];return {...Object.assign({},...(s.allOf??[]).map(x=>x.$ref?properties(x.$ref.split('/').at(-1)):x.properties??{})),...s.properties};}
const operations=[['connections','post',201],['connections','get',200],['connections/{id}','patch',200],['connections/{id}/status','get',200],['connections/{id}/batches','post',200],['connections/{id}/reconciliations','post',201],['connections/{id}/reconciliations/{snapshotId}/complete','post',200],['records','get',200],['records/{id}','get',200]];
describe('approved Phase 6 OpenAPI and synthetic Android fixtures',()=>{
 it('declares nine authenticated operations and safe common errors with Retry-After',()=>{
  let count=0;for(const [path,method,status]of operations){const op=api.paths[`/api/v1/health-sync/${path}`][method];expect(op.security).toEqual([{bearer:[]}]);expect(op.responses[status]).toBeDefined();for(const code of [400,401,403,404,409,413,422,429,503])expect(op.responses[code].content['application/json'].schema.$ref).toContain('ApiErrorEnvelopeDto');expect(op.responses[429].headers['Retry-After'].schema.minimum).toBe(1);count++;}expect(count).toBe(9);
  for(const path of ['health','auth/login','medical-records','body-metrics','vital-signs','reminders','water-intakes','food-entries','mood-entries'])expect(api.paths[`/api/v1/${path}`]).toBeDefined();
 });
 it('requires UUID retry headers for the four idempotent mutation kinds',()=>{
  for(const [path,method]of operations.filter(([,m])=>m==='post'))expect(api.paths[`/api/v1/health-sync/${path}`][method].parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({in:'header',required:true,schema:{format:'uuid'}});
  expect(properties('SyncConnectionPatchDto').expectedVersion).toMatchObject({minimum:1,maximum:2147483647});expect(properties('SyncBatchDto').sequence.maximum).toBe(Number.MAX_SAFE_INTEGER-1);expect(properties('SyncReceiptDto').nextSequence.maximum).toBe(Number.MAX_SAFE_INTEGER);
 });
 it('exposes six typed payload alternatives and preserves values without manual decimal rounding',()=>{
  const names={STEPS:'SyncStepsDto',HEART_RATE:'SyncHeartDto',SLEEP:'SyncSleepDto',EXERCISE:'SyncExerciseDto',WEIGHT:'SyncWeightDto',HEIGHT:'SyncHeightDto'};
  for(const [type,name]of Object.entries(names)){expect(Object.keys(properties(name)).sort()).toEqual(Object.keys(f.payloads[type]).sort());expect(properties('SyncUpsertDto').payload.oneOf).toContainEqual({$ref:`#/components/schemas/${name}`});}
  expect(properties('SyncWeightDto').weightKg.multipleOf).toBeUndefined();expect(properties('SyncHeightDto').heightCm.maximum).toBe(300);expect(properties('SyncStageDto').stageCode.maximum).toBe(2147483647);expect(properties('SyncHeartSampleDto').bpm.maximum).toBe(1000);
  expect(properties('SyncBatchDto').changes).toMatchObject({maxItems:100,items:{discriminator:{propertyName:'operation'}}});expect(properties('SyncBatchDto').changes.items.oneOf).toHaveLength(3);
 });
 it('limits nanosecond formatting to source-time fields and keeps normal audit timestamps',()=>{
  for(const [name,field]of [['SyncUpsertDto','sourceModifiedAt'],['SyncWeightDto','time'],['SyncStepsDto','startTime'],['SyncSnapshotCreateDto','from']]){const property=properties(name)[field];expect(property.format).toBe('date-time');expect(property.pattern).toContain('{1,9}');}
  expect(properties('SyncConnectionDto').createdAt.pattern).toBeUndefined();expect(properties('SyncReceiptDto').processedAt.pattern).toBeUndefined();expect(properties('BodyMetricDto').measuredAt.pattern??'').not.toContain('{1,9}');
 });
 it('declares required list filters, privacy-safe responses and explicit coverage',()=>{
  const params=api.paths['/api/v1/health-sync/records'].get.parameters;for(const name of ['connectionId','recordType'])expect(params.find(p=>p.name===name).required).toBe(true);expect(params.map(p=>p.name).sort()).toEqual(['connectionId','recordType','page','pageSize','from','to'].sort());
  expect(properties('SyncResultDto').outcome.enum).toEqual(f.outcomes);expect(properties('SyncStreamDto').coverageState.enum).toEqual(['NEVER_SYNCED','COMPLETE_WITHIN_WINDOW','PARTIAL','REBASE_REQUIRED']);
  for(const name of ['SyncConnectionDto','SyncRecordDto','SyncRecordDetailDto','SyncReceiptDto'])for(const key of ['userId','creationDigest','payloadDigest','receiptDigest','idempotencyKey','deletedAt'])expect(properties(name)[key]).toBeUndefined();expect(properties('SyncRecordDto').payload).toBeUndefined();expect(properties('SyncRecordDetailDto').payload.oneOf).toHaveLength(6);
  for(const [name,data]of [['SyncConnectionDto',f.connection.data],['SyncReceiptDto',f.receipt.data],['SyncCountsDto',f.receipt.data.counts],['SyncResultDto',f.receipt.data.results[0]],['SyncSnapshotDto',f.snapshot.data],['SyncSnapshotResultDto',f.snapshotResult.data]])expect(Object.keys(properties(name)).sort()).toEqual(Object.keys(data).sort());
 });
 it('records dual approval and registers the new error without implying device acceptance',()=>{
  expect(contract).toContain('Backend approval: **APPROVED**');expect(contract).toContain('Android approval: **APPROVED**');expect(contract).toContain('Cả hai đã duyệt, gồm migration local');for(const code of f.newErrors)expect(integration).toContain(code);expect(api.info.description).toContain('CCR-008, DB-P6-001 and ADR-009 approved');expect(api.info.description).toContain('Android/device acceptance pending');
 });
});
