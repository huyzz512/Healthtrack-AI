import { randomUUID } from 'node:crypto';
import { jest } from '@jest/globals';
import { configuration, digest } from '../dist/modules/reminders/reminder-input.js';
import { eligible, firstWallInstant, localDayExists, timezone } from '../dist/modules/reminders/reminder-time.js';
import { RemindersApplicationService } from '../dist/modules/reminders/reminders.service.js';
import { WaterIntakeApplicationService } from '../dist/modules/reminders/water-intake.service.js';

const days=[1,2,3,4,5,6,7],now=new Date('2026-11-30T00:00:00Z'),principal={userId:randomUUID(),familyId:randomUUID()};
const water={type:'WATER',title:'Water',timezone:'UTC',startDate:'2026-01-01',targetAmountMl:2000,schedule:{kind:'WATER_INTERVAL',weekdays:days,startTime:'08:00',endTime:'20:00',intervalMinutes:120}};
const sleep={type:'SLEEP',title:'Bedtime',timezone:'UTC',startDate:'2026-01-01',schedule:{kind:'SLEEP_DAILY',weekdays:days,bedtime:'22:00',wakeTime:'06:00',remindBeforeMinutes:30}};
const medication={type:'MEDICATION',title:'Medicine',timezone:'UTC',startDate:'2026-01-01',schedule:{kind:'MEDICATION_TIMES',weekdays:days,times:['20:00','08:00']},medication:{medicationName:'Synthetic medicine',dosage:'  Prescribed text  ',instructions:null}};
const appointment={type:'APPOINTMENT',title:'Personal visit',timezone:'UTC',schedule:{kind:'APPOINTMENT_ONCE',remindBeforeMinutes:0},appointment:{scheduledAt:now.toISOString()}};
const code=value=>expect.objectContaining({response:expect.objectContaining({code:value,details:null})});
const stored=config=>({...config,id:randomUUID(),userId:principal.userId,version:1,createdAt:now,updatedAt:now,deletedAt:null,creationDigest:digest(config),idempotencyKey:randomUUID(),scheduleContractVersion:1});
const revision=(input=water,zone='UTC')=>({...configuration({...input,timezone:zone}),reminderId:randomUUID(),version:1,effectiveFrom:new Date('2026-01-01T00:00:00Z'),effectiveTo:null});

describe('approved reminder configuration',()=>{
  it.each([water,sleep,medication,appointment])('normalizes $type without inventing clinical values',input=>{
    const cfg=configuration(input);expect(cfg.type).toBe(input.type);expect(cfg.notes).toBeNull();expect(cfg.status).toBe('ACTIVE');
    if(input.type==='MEDICATION'){expect(cfg.medication.dosage).toBe('  Prescribed text  ');expect(cfg.schedule.times).toEqual(['08:00','20:00']);}
  });
  it('honors 150 code-point titles and canonicalizes supported aliases',()=>{
    expect(configuration({...water,title:'🙂'.repeat(150),timezone:'US/Eastern'}).title.length).toBe(300);
    expect(timezone('US/Eastern')).toBe('America/New_York');expect(timezone('Etc/UTC')).toBe('UTC');
    expect(timezone('Asia/Saigon')).toBe('Asia/Ho_Chi_Minh');expect(timezone('Asia/Ho_Chi_Minh')).toBe('Asia/Ho_Chi_Minh');
    expect(()=>configuration({...water,title:'x'.repeat(151)})).toThrow();
    for(const zone of ['EST','GMT+7','+07:00','No/SuchZone'])expect(()=>timezone(zone)).toThrow();
  });
  it('supports positive Int storage bounds without defining health targets',()=>{
    for(const targetAmountMl of [1,2147483647])expect(configuration({...water,targetAmountMl}).targetAmountMl).toBe(targetAmountMl);
    for(const targetAmountMl of [0,-1,2147483648,1.5])expect(()=>configuration({...water,targetAmountMl})).toThrow();
  });
  it('enforces same-day water bounds, interval and explicit unique weekdays',()=>{
    for(const schedule of [{...water.schedule,startTime:'20:00'},{...water.schedule,endTime:'07:00'},{...water.schedule,intervalMinutes:0},{...water.schedule,intervalMinutes:1441},{...water.schedule,weekdays:[]},{...water.schedule,weekdays:[1,1]},{...water.schedule,weekdays:[0]},{...water.schedule,startTime:'8:00'}])expect(()=>configuration({...water,schedule})).toThrow();
    expect(configuration({...water,schedule:{...water.schedule,weekdays:[7,1],intervalMinutes:1440}}).schedule.weekdays).toEqual([1,7]);
  });
  it('preserves next-day/equal wake configuration and accepted lead boundaries',()=>{
    for(const wakeTime of ['06:00','22:00'])for(const lead of [0,1439])expect(configuration({...sleep,schedule:{...sleep.schedule,wakeTime,remindBeforeMinutes:lead}}).schedule.wakeTime).toBe(wakeTime);
    for(const remindBeforeMinutes of [-1,1440,0.5])expect(()=>configuration({...sleep,schedule:{...sleep.schedule,remindBeforeMinutes}})).toThrow();
  });
  it('requires valid medication name/time; bounds unique daily slots and dosage text',()=>{
    for(const value of [{...medication,medication:{medicationName:''}},{...medication,medication:{medicationName:'Example',dosage:'   '}},{...medication,schedule:{...medication.schedule,times:[]}},{...medication,schedule:{...medication.schedule,times:['08:00','08:00']}},{...medication,schedule:{...medication.schedule,times:['24:00']}}])expect(()=>configuration(value)).toThrow();
    expect(configuration({...medication,schedule:{...medication.schedule,times:Array.from({length:24},(_,i)=>`${String(i).padStart(2,'0')}:00`)}}).schedule.times).toHaveLength(24);
  });
  it('rejects inconsistent type-specific fields, nested unknowns and date bounds',()=>{
    for(const input of [{...water,medication:medication.medication},{...sleep,targetAmountMl:2000},{...water,schedule:{...water.schedule,kind:'SLEEP_DAILY'}},{...water,schedule:{...water.schedule,deviceToken:'private'}},{...water,startDate:'2026-02-29'},{...water,startDate:null},{...water,endDate:'2025-12-31'},{...appointment,startDate:'2026-01-01'}])expect(()=>configuration(input)).toThrow();
    expect(configuration({...water,endDate:'2026-01-01'}).endDate).toBe('2026-01-01');
  });
});

describe('IANA due-slot policy',()=>{
  it('skips a nonexistent spring wall time and selects only the first fall occurrence',()=>{
    expect(firstWallInstant('2026-03-08','02:30','America/New_York')).toBeNull();
    expect(firstWallInstant('2026-11-01','01:30','America/New_York').toISOString()).toBe('2026-11-01T05:30:00.000Z');
    const rev=revision({...medication,schedule:{...medication.schedule,times:['01:30']}},'America/New_York');
    expect(eligible(rev,new Date('2026-11-01T05:30:00Z'))).toBe(true);expect(eligible(rev,new Date('2026-11-01T06:30:00Z'))).toBe(false);
  });
  it('handles half-hour folds and quarter-hour zones',()=>{
    expect(firstWallInstant('2026-04-05','01:45','Australia/Lord_Howe').toISOString()).toBe('2026-04-04T14:45:00.000Z');
    expect(firstWallInstant('2026-11-01','08:00','Asia/Kathmandu').toISOString()).toBe('2026-11-01T02:15:00.000Z');
  });
  it('distinguishes a wholly skipped local date from a midnight gap',()=>{
    expect(localDayExists('2011-12-30','Pacific/Apia')).toBe(false);
    expect(localDayExists('2011-12-29','Pacific/Apia')).toBe(true);
    expect(localDayExists('2018-11-04','America/Sao_Paulo')).toBe(true);
    for(const date of ['0001-01-01','9999-12-31'])for(const zone of ['UTC','Asia/Kathmandu'])expect(localDayExists(date,zone)).toBe(true);
  });
  it('enforces interval slots, weekdays, date bounds and half-open revision boundaries',()=>{
    const rev=revision();
    expect(eligible(rev,new Date('2026-11-30T08:00:00Z'))).toBe(true);
    for(const time of ['07:00','09:00','20:00'])expect(eligible(rev,new Date(`2026-11-30T${time}:00Z`))).toBe(false);
    expect(eligible({...rev,effectiveFrom:new Date('2026-11-30T08:00:00.001Z')},new Date('2026-11-30T08:00:00Z'))).toBe(false);
    expect(eligible({...rev,effectiveTo:new Date('2026-11-30T08:00:00Z')},new Date('2026-11-30T08:00:00Z'))).toBe(false);
    expect(eligible({...rev,status:'PAUSED'},new Date('2026-11-30T08:00:00Z'))).toBe(false);
    expect(eligible({...rev,endDate:'2026-11-29'},new Date('2026-11-30T08:00:00Z'))).toBe(false);
    expect(eligible({...rev,schedule:{...rev.schedule,weekdays:[7]}},new Date('2026-11-30T08:00:00Z'))).toBe(false);
  });
  it('uses bedtime or appointment due time rather than the earlier notification',()=>{
    expect(eligible(revision(sleep),new Date('2026-11-29T22:00:00Z'))).toBe(true);
    expect(eligible(revision(sleep),new Date('2026-11-29T21:30:00Z'))).toBe(false);
    const r={...revision(appointment),schedule:{...appointment.schedule,appointmentScheduledAt:now.toISOString()}};
    expect(eligible(r,now)).toBe(true);expect(eligible(r,new Date(+now-1))).toBe(false);
  });
});

describe('private application behavior',()=>{
  let repo,reminders,intakes,auth;
  beforeEach(()=>{
    auth={readAuthorized:jest.fn((_p,work)=>work({})),runAuthorized:jest.fn((_p,work)=>work({}))};
    repo={reminder:jest.fn(),reminderKey:jest.fn(async()=>null),createReminder:jest.fn(async(_s,_o,c)=>stored(c)),waterKey:jest.fn(async()=>null),createWater:jest.fn(async()=>null),waterTotal:jest.fn(async()=>({exists:true,total:'0',count:'0'}))};
    reminders=new RemindersApplicationService(auth,repo,{now:()=>now});intakes=new WaterIntakeApplicationService(auth,repo,{now:()=>now});
  });
  it('accepts server-now appointments, rejects past new ones but replays committed old appointments',async()=>{
    expect((await reminders.create(principal,appointment,randomUUID())).appointment.scheduledAt).toBe(now.toISOString());
    const old={...appointment,appointment:{scheduledAt:new Date(+now-1).toISOString()}};
    await expect(reminders.create(principal,old,randomUUID())).rejects.toEqual(code('REMINDER_INVALID_SCHEDULE'));
    repo.reminderKey.mockResolvedValue(stored(configuration(old)));
    expect((await reminders.create(principal,old,randomUUID())).appointment.scheduledAt).toBe(old.appointment.scheduledAt);
  });
  it('returns current edited retry state and prevents key conflict/deleted resurrection',async()=>{
    const cfg=configuration(water),row={...stored(cfg),title:'Edited',version:2};repo.reminderKey.mockResolvedValue(row);
    expect(await reminders.create(principal,water,randomUUID())).toMatchObject({title:'Edited',version:2});
    await expect(reminders.create(principal,{...water,title:'Different original'},randomUUID())).rejects.toEqual(code('IDEMPOTENCY_CONFLICT'));
    repo.reminderKey.mockResolvedValue({...row,deletedAt:now});await expect(reminders.create(principal,water,randomUUID())).rejects.toEqual(code('RESOURCE_DELETED'));
  });
  it('hides uncontracted legacy schedule/children and private persistence metadata',async()=>{
    const row={...stored(configuration(medication)),scheduleContractVersion:null,schedule:{legacy:'private'}};repo.reminder.mockResolvedValue(row);
    const result=await reminders.get(principal,row.id);expect(result).toMatchObject({requiresReview:true,schedule:null,medication:null,appointment:null});
    for(const field of ['userId','creationDigest','idempotencyKey','deletedAt','scheduleContractVersion'])expect(result).not.toHaveProperty(field);
    await expect(reminders.update(principal,row.id,{expectedVersion:1,title:'Partial'})).rejects.toEqual(code('FORBIDDEN_RESOURCE'));
  });
  it('does not accept a notification-permission dependency or owner assignment',async()=>{
    for(const extra of [{notificationPermission:false},{userId:principal.userId},{version:3},{deviceToken:'private'}])await expect(reminders.create(principal,{...water,...extra},randomUUID())).rejects.toEqual(code('VALIDATION_FAILED'));
  });
  it('preserves exact safe integer totals and rejects overflow without rounding',async()=>{
    repo.waterTotal.mockResolvedValue({exists:true,total:'9007199254740991',count:'3'});
    expect((await intakes.summary(principal,{date:'2026-11-01',timezone:'UTC'})).totalAmountMl).toBe(Number.MAX_SAFE_INTEGER);
    repo.waterTotal.mockResolvedValue({exists:true,total:'9007199254740993',count:'4'});
    await expect(intakes.summary(principal,{date:'2026-11-01',timezone:'UTC'})).rejects.toEqual(code('DATABASE_UNAVAILABLE'));
    expect(auth.runAuthorized).toHaveBeenCalled();
  });
  it('matches water reminder targetAmountMl across Asia/Saigon and Asia/Ho_Chi_Minh aliases',async()=>{
    repo.waterTotal.mockResolvedValue({exists:true,total:'500',count:'2'});
    for(const storedZone of ['Asia/Saigon','Asia/Ho_Chi_Minh']){
      const row={...stored(configuration({...water,timezone:'Asia/Ho_Chi_Minh',targetAmountMl:2200})),timezone:storedZone};
      repo.reminder.mockResolvedValue(row);
      for(const queryZone of ['Asia/Saigon','Asia/Ho_Chi_Minh']){
        const summary=await intakes.summary(principal,{date:'2026-11-01',timezone:queryZone,reminderId:row.id});
        expect(summary).toMatchObject({date:'2026-11-01',timezone:'Asia/Ho_Chi_Minh',totalAmountMl:500,entryCount:2,reminderId:row.id,targetAmountMl:2200,targetVersion:1});
      }
    }
  });
  it('rejects non-positive/fractional/future intake and does not guess quantity',async()=>{
    for(const amountMl of [0,-1,1.5,2147483648])await expect(intakes.create(principal,{amountMl,consumedAt:now.toISOString()},randomUUID())).rejects.toEqual(code('WATER_INTAKE_INVALID'));
    await expect(intakes.create(principal,{amountMl:'250',consumedAt:now.toISOString()},randomUUID())).rejects.toEqual(code('VALIDATION_FAILED'));
    await expect(intakes.create(principal,{amountMl:250,consumedAt:new Date(+now+1).toISOString()},randomUUID())).rejects.toEqual(code('WATER_INTAKE_INVALID'));
    expect(repo.createWater).not.toHaveBeenCalled();
  });
});
