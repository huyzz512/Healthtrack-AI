import { randomUUID } from 'node:crypto';
import { jest } from '@jest/globals';
import { BodyMetricsApplicationService, calculateBmi } from '../dist/modules/body-metrics/body-metrics.service.js';
import { VitalSignsApplicationService } from '../dist/modules/vital-signs/vital-signs.service.js';
import { instant } from '../dist/common/measurements/measurement.js';

const principal = { userId: randomUUID(), familyId: randomUUID() };
const now = new Date('2026-11-30T00:00:00.000Z'), measuredAt = '2026-11-01T07:30:00Z';
const clock = { now: () => now };
const auth = { readAuthorized: (_p, work) => work({}), runAuthorized: (_p, work) => work({}) };
const code = value => expect.objectContaining({ response: expect.objectContaining({ code: value, details: null }) });
const body = { heightCm: 170, weightKg: 65, measuredAt };
const row = values => ({ id: randomUUID(), userId: principal.userId, values, measuredAt: new Date(measuredAt), sourceType: 'USER_INPUT', sourceApp: null, sourceDevice: null, sourceRecordId: null, version: 1, createdAt: now, updatedAt: now, deletedAt: null, idempotencyKey: null, creationDigest: null });
let repo, bodies, vitals;
beforeEach(() => {
  repo = { byKey: jest.fn(async () => null), create: jest.fn(async (_s,_o,values,measuredAt) => ({...row(values),measuredAt})), find: jest.fn(), update: jest.fn(async (_s,_o,_id,_v,values,measuredAt) => ({...row(values),measuredAt})), list: jest.fn(async () => ({ rows: [], total: 0 })), remove: jest.fn() };
  bodies = new BodyMetricsApplicationService(auth, repo, clock);
  vitals = new VitalSignsApplicationService(auth, repo, clock);
});

describe('approved measurement rules', () => {
  it.each([[170,65,22.49],[200,40.02,10.01],[80,300,468.75],[250,5,0.8]])('calculates BMI from %s cm / %s kg with exact half-up result %s', (h,w,bmi) => {
    expect(calculateBmi(h,w)).toBe(bmi);
  });
  it('accepts inclusive body limits and preserves two-decimal input', async () => {
    for (const [heightCm,weightKg] of [[80,5],[250,300],[170.01,65.01]]) {
      const result = await bodies.create(principal,{heightCm,weightKg,measuredAt},randomUUID());
      expect(result).toMatchObject({heightCm,weightKg,bmi:calculateBmi(heightCm,weightKg)});
    }
  });
  it.each([{heightCm:79.99},{heightCm:250.01},{weightKg:4.99},{weightKg:300.01},{heightCm:170.001},{weightKg:null}])('rejects body domain input %j', async input => {
    await expect(bodies.create(principal,{...body,...input},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
    expect(repo.create).not.toHaveBeenCalled();
  });
  it.each([{heightCm:'170'},{weightKg:true},{weightKg:Infinity},{bmi:22.5},{userId:principal.userId},{sourceType:'HEALTH_CONNECT'}])('rejects malformed or server-owned fields %j', async input => {
    await expect(bodies.create(principal,{...body,...input},randomUUID())).rejects.toEqual(code('VALIDATION_FAILED'));
  });
  it('requires both manual dimensions instead of silently reusing saved height', async () => {
    await expect(bodies.create(principal,{weightKg:65,measuredAt},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
  });
  it.each([
    ['heartRateBpm',20,250],['bodyTemperatureCelsius',30,45],['respiratoryRatePerMin',4,60],['oxygenSaturationPercent',50,100],
  ])('validates both inclusive %s limits and outside values', async (field,min,max) => {
    for (const value of [min,max]) expect((await vitals.create(principal,{measuredAt,[field]:value},randomUUID()))[field]).toBe(value);
    for (const value of [min-0.01,max+0.01]) await expect(vitals.create(principal,{measuredAt,[field]:value},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
  });
  it('accepts BP technical boundaries only as a consistent pair', async () => {
    for (const [systolicMmHg,diastolicMmHg] of [[50,30],[260,180]]) {
      expect(await vitals.create(principal,{measuredAt,systolicMmHg,diastolicMmHg},randomUUID())).toMatchObject({systolicMmHg,diastolicMmHg});
    }
    for(const values of [{systolicMmHg:49,diastolicMmHg:30},{systolicMmHg:261,diastolicMmHg:80},{systolicMmHg:120,diastolicMmHg:29},{systolicMmHg:200,diastolicMmHg:181},{systolicMmHg:80,diastolicMmHg:80},{systolicMmHg:80,diastolicMmHg:90},{systolicMmHg:120}]) {
      await expect(vitals.create(principal,{measuredAt,...values},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
    }
  });
  it.each([{heartRateBpm:70.5},{systolicMmHg:120.5,diastolicMmHg:80},{bodyTemperatureCelsius:36.555},{respiratoryRatePerMin:12.001},{oxygenSaturationPercent:99.999},{}])('rejects vital precision or absent readings %j', async input => {
    await expect(vitals.create(principal,{measuredAt,...input},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
  });
  it('preserves missing vital fields as null, accepts decimal respiration and offers no risk label', async () => {
    const result = await vitals.create(principal,{measuredAt,respiratoryRatePerMin:12.25,bodyTemperatureCelsius:36.55},randomUUID());
    expect(result).toMatchObject({heartRateBpm:null,systolicMmHg:null,diastolicMmHg:null,oxygenSaturationPercent:null,respiratoryRatePerMin:12.25});
    expect(result).not.toHaveProperty('risk');
    await expect(vitals.create(principal,{measuredAt,bodyTemperatureFahrenheit:98.6},randomUUID())).rejects.toEqual(code('VALIDATION_FAILED'));
  });
  it('validates PATCH after merging omitted values; explicit null clears only the requested fields', async () => {
    const current = row({heartRateBpm:70,systolicMmHg:120,diastolicMmHg:80,bodyTemperatureCelsius:null,respiratoryRatePerMin:null,oxygenSaturationPercent:null});
    repo.find.mockResolvedValue(current);
    await expect(vitals.update(principal,current.id,{expectedVersion:1,systolicMmHg:null})).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
    const result = await vitals.update(principal,current.id,{expectedVersion:1,systolicMmHg:null,diastolicMmHg:null});
    expect(result).toMatchObject({heartRateBpm:70,systolicMmHg:null,diastolicMmHg:null});
    repo.find.mockResolvedValue(row({heartRateBpm:70,systolicMmHg:null,diastolicMmHg:null,bodyTemperatureCelsius:null,respiratoryRatePerMin:null,oxygenSaturationPercent:null}));
    await expect(vitals.update(principal,current.id,{expectedVersion:1,heartRateBpm:null})).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
  });
  it('recomputes BMI after editing a dimension and does not mutate creation metadata', async () => {
    const current = row({heightCm:170,weightKg:65,bmi:22.49}); repo.find.mockResolvedValue(current);
    expect(await bodies.update(principal,current.id,{expectedVersion:1,weightKg:70})).toMatchObject({heightCm:170,weightKg:70,bmi:24.22});
    expect(repo.update.mock.calls[0].slice(2,5)).toEqual([current.id,1,{heightCm:170,weightKg:70,bmi:24.22}]);
  });
});

describe('time, history and private application boundary', () => {
  it('normalizes legal UTC precision and rejects impossible/noncanonical instants', () => {
    for(const value of ['0001-01-01T00:00:00Z','2024-02-29T00:00:00.1Z',measuredAt,now.toISOString()]) expect(instant(value).toISOString()).toMatch(/\.\d{3}Z$/);
    for(const value of ['0000-01-01T00:00:00Z','2026-02-29T00:00:00Z','2026-11-01T24:00:00Z','2026-11-01T23:59:60Z','2026-11-01','2026-11-01T00:00:00+00:00','2026-11-01T00:00:00.1234Z','2026-13-01T00:00:00Z']) expect(() => instant(value)).toThrow();
  });
  it('accepts exactly server-now and rejects a millisecond in the future', async () => {
    expect((await bodies.create(principal,{...body,measuredAt:now.toISOString()},randomUUID())).measuredAt).toBe(now.toISOString());
    await expect(bodies.create(principal,{...body,measuredAt:new Date(+now+1).toISOString()},randomUUID())).rejects.toEqual(code('HEALTH_METRIC_INVALID'));
  });
  it('validates pagination, interval, source and feature-specific metric filters', async () => {
    for(const query of [{page:'0'},{page:'01'},{page:'1000001'},{pageSize:'101'},{page:['1','2']},{from:measuredAt,to:measuredAt},{from:'2026-11-01'},{sourceType:'OTHER'},{metric:'HEART_RATE'}]) await expect(bodies.list(principal,query)).rejects.toEqual(code('VALIDATION_FAILED'));
    expect((await vitals.list(principal,{from:measuredAt,to:now.toISOString(),metric:'HEART_RATE',sourceType:'HEALTH_CONNECT',page:'2',pageSize:'1'})).meta).toEqual({page:2,pageSize:1,total:0});
    expect(repo.list.mock.calls[0][2]).toMatchObject({from:new Date(measuredAt),to:now,metric:'HEART_RATE',sourceType:'HEALTH_CONNECT'});
  });
  it('never exposes owner or private retry metadata and preserves null legacy readings', async () => {
    const current = row({heightCm:null,weightKg:65,bmi:null}); current.sourceType='HEALTH_CONNECT'; current.sourceRecordId='synthetic-source'; repo.find.mockResolvedValue(current);
    const result=await bodies.get(principal,current.id);
    expect(result).toMatchObject({heightCm:null,bmi:null,sourceRecordId:'synthetic-source'});
    for(const field of ['values','userId','creationDigest','idempotencyKey','deletedAt']) expect(result).not.toHaveProperty(field);
  });
  it('denies every non-manual source before attempting a write', async () => {
    for(const sourceType of ['HEALTH_CONNECT','IMPORTED','SYSTEM_GENERATED']) {
      const current={...row({heightCm:170,weightKg:65,bmi:22.49}),sourceType}; repo.find.mockResolvedValue(current);
      await expect(bodies.update(principal,current.id,{expectedVersion:1,weightKg:70})).rejects.toEqual(code('FORBIDDEN_RESOURCE'));
      await expect(bodies.remove(principal,current.id,{expectedVersion:1})).rejects.toEqual(code('FORBIDDEN_RESOURCE'));
    }
    expect(repo.update).not.toHaveBeenCalled(); expect(repo.remove).not.toHaveBeenCalled();
  });
  it('checks ID/key/version formats and rejects empty edits', async () => {
    await expect(bodies.create(principal,body,'bad-key')).rejects.toEqual(code('VALIDATION_FAILED'));
    await expect(bodies.get(principal,'bad-id')).rejects.toEqual(code('VALIDATION_FAILED'));
    for(const expectedVersion of [0,-1,1.1,'1',2147483647]) await expect(bodies.remove(principal,randomUUID(),{expectedVersion})).rejects.toEqual(code('VALIDATION_FAILED'));
    await expect(bodies.update(principal,randomUUID(),{expectedVersion:1})).rejects.toEqual(code('VALIDATION_FAILED'));
  });
  it('turns persistence failures into a sanitized 503', async () => {
    repo.create.mockRejectedValue(new Error('sensitive-reading-marker'));
    await expect(bodies.create(principal,body,randomUUID())).rejects.toEqual(code('DATABASE_UNAVAILABLE'));
  });
});
