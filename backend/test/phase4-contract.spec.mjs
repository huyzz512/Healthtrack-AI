import { readFile } from 'node:fs/promises';
const fixture=JSON.parse(await readFile(new URL('./fixtures/phase4-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const contract=await readFile(new URL('../../docs/governance/contract-changes/CCR-005-reminders-water-intake.md',import.meta.url),'utf8');
const schemas=api.components.schemas;
const operations=[['/reminders',['get','post']],['/reminders/{id}',['get','patch','delete']],['/reminders/{id}/occurrences',['post']],['/reminder-occurrences',['get']],['/water-intakes',['get','post']],['/water-intakes/{id}',['get','patch','delete']],['/water-intakes/summary',['get']]];

describe('approved Phase 4 wire compatibility',()=>{
  it('describes all thirteen authenticated operations and retains prior phases',()=>{
    let count=0;for(const [path,methods]of operations)for(const method of methods){const op=api.paths[`/api/v1${path}`][method];expect(op.security).toEqual([{bearer:[]}]);for(const status of [400,401,403,404,409,410,413,422,503])expect(op.responses[String(status)]).toBeDefined();count++;}expect(count).toBe(13);
    for(const path of ['/api/v1/health','/api/v1/auth/login','/api/v1/health-profile','/api/v1/medical-records','/api/v1/body-metrics','/api/v1/vital-signs'])expect(api.paths[path]).toBeDefined();
  });
  it('matches complete synthetic response fields and existing shared enum values',()=>{
    for(const data of [...Object.values(fixture.reminders),fixture.legacy])expect(Object.keys(data.data).sort()).toEqual(Object.keys(schemas.ReminderDto.properties).sort());
    for(const [name,value]of [['ReminderOccurrenceDto',fixture.outcome],['WaterIntakeDto',fixture.water],['WaterSummaryDto',fixture.summary]])expect(Object.keys(schemas[name].properties).sort()).toEqual(Object.keys(value.data).sort());
    expect(schemas.ReminderDto.properties.type.enum).toEqual(fixture.reminderTypes);expect(schemas.ReminderDto.properties.status.enum).toEqual(fixture.reminderStatuses);expect(schemas.ReminderOccurrenceDto.properties.status.enum).toEqual(fixture.occurrenceStatuses);
    for(const name of ['ReminderDto','ReminderOccurrenceDto','WaterIntakeDto'])for(const field of ['userId','idempotencyKey','creationDigest','actionDigest','scheduleContractVersion','revisions','deletedAt'])expect(schemas[name].properties[field]).toBeUndefined();
  });
  it('pins typed schedules, nested replacement shapes and legacy-null scheduling',()=>{
    expect(schemas.ReminderCreateDto.required.slice().sort()).toEqual(['schedule','timezone','title','type']);expect(schemas.ReminderPatchDto.required).toEqual(['expectedVersion']);expect(schemas.ReminderPatchDto.properties.type).toBeUndefined();
    expect(schemas.ReminderCreateDto.properties.title.maxLength).toBe(150);
    expect(schemas.ReminderCreateDto.properties.schedule.oneOf.map(s=>s.$ref)).toEqual(['WaterScheduleDto','SleepScheduleDto','MedicationScheduleDto','AppointmentScheduleDto'].map(name=>`#/components/schemas/${name}`));
    expect(schemas.ReminderDto.properties.schedule.oneOf).toContainEqual({type:'object',nullable:true,enum:[null]});
    expect(schemas.WaterScheduleDto.properties.weekdays.items).toMatchObject({type:'integer',minimum:1,maximum:7});expect(schemas.WaterScheduleDto.properties.intervalMinutes).toMatchObject({minimum:1,maximum:1440});
    expect(schemas.AppointmentScheduleDto.properties.remindBeforeMinutes.minimum).toBe(0);expect(schemas.SleepScheduleDto.properties.remindBeforeMinutes.maximum).toBe(1439);
    expect(schemas.MedicationInputDto.required).toEqual(['medicationName']);expect(schemas.MedicationDetailsDto.required).toEqual(['medicationName','dosage','instructions']);
    expect(schemas.ReminderOccurrenceDto.properties.reminderVersion.nullable).toBe(true);expect(schemas.ReminderOccurrenceDto.properties.actedAt.nullable).toBe(true);
  });
  it('pins UUID retry headers, explicit version/delete bodies and outcome natural-key reporting',()=>{
    for(const collection of ['reminders','water-intakes']){const root=api.paths[`/api/v1/${collection}`],detail=api.paths[`/api/v1/${collection}/{id}`];expect(root.post.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,schema:{format:'uuid'}});expect(root.post.responses['201']).toBeDefined();expect(detail.delete.responses['204']).toBeDefined();expect(detail.delete.requestBody.content['application/json'].schema.$ref).toBe('#/components/schemas/MeasurementVersionDto');}
    const report=api.paths['/api/v1/reminders/{id}/occurrences'].post;expect(report.parameters.some(p=>p.name==='Idempotency-Key')).toBe(false);expect(schemas.OccurrenceReportDto.required.slice().sort()).toEqual(['actedAt','reminderVersion','scheduledAt','status']);expect(schemas.OccurrenceReportDto.properties.status.enum).toEqual(['COMPLETED','SKIPPED','MISSED']);
    expect(schemas.WaterIntakeCreateDto.required).toEqual(['amountMl','consumedAt']);expect(schemas.WaterIntakeCreateDto.properties.amountMl).toMatchObject({type:'integer',minimum:1,maximum:2147483647});expect(schemas.WaterIntakePatchDto.required).toEqual(['expectedVersion']);
    for(const field of ['userId','notificationPermission','deviceToken'])expect(schemas.ReminderCreateDto.properties[field]).toBeUndefined();
  });
  it('describes exact query names, mandatory local-day input and flat pagination',()=>{
    for(const [path,names]of [['/reminders',['page','pageSize','type','status']],['/reminder-occurrences',['page','pageSize','type','status','reminderId','from','to']],['/water-intakes',['page','pageSize','from','to']],['/water-intakes/summary',['date','timezone','reminderId']]]){const params=api.paths[`/api/v1${path}`].get.parameters;expect(params.map(p=>p.name).sort()).toEqual(names.slice().sort());if(path.endsWith('summary'))expect(params.filter(p=>p.required).map(p=>p.name).sort()).toEqual(['date','timezone']);}
    for(const name of ['ReminderListDto','OccurrenceListDto','WaterIntakeListDto']){expect(schemas[name].properties.data.type).toBe('array');expect(schemas[name].properties.meta.$ref).toBe('#/components/schemas/ReminderMetaDto');}
    const pattern=new RegExp(schemas.WaterIntakeCreateDto.properties.consumedAt.pattern);expect(pattern.test(fixture.waterCreate.consumedAt)).toBe(true);expect(pattern.test('2026-11-29T08:05:00+00:00')).toBe(false);
  });
  it('keeps every client error documented and proposal approval separate from runtime acceptance',()=>{
    for(const {code}of Object.values(fixture.errors))expect(contract).toContain(code);expect(contract).toContain('APPROVED for implementation');expect(api.info.description).toContain('CCR-005 and DB-P4-001 approved');expect(fixture.status).toContain('runtime integration pending');
  });
});
