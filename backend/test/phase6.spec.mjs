import { readFile } from 'node:fs/promises';
import { randomUUID } from 'node:crypto';
import { EventEmitter } from 'node:events';
import { nanos, instant, observation, changes, batchDigest, SYNC_TYPES, types, sourceId, pagination } from '../dist/modules/health-sync/health-sync.input.js';
import { HealthSyncThrottleGuard } from '../dist/modules/health-sync/health-sync.guard.js';
import { healthSyncIngress } from '../dist/modules/health-sync/health-sync.ingress.js';
const f=JSON.parse(await readFile(new URL('./fixtures/phase6-contract.json',import.meta.url),'utf8'));
const now=nanos('2026-12-05T00:00:00Z');
const upsert=(type)=>({changeId:randomUUID(),operation:'UPSERT',sourceRecordId:'synthetic-001',sourceApp:f.sourceApp,sourceDeviceType:null,sourceModifiedAt:f.sourceModifiedAt,payload:structuredClone(f.payloads[type])});

describe('Health Connect source precision and strict typed input',()=>{
 it.each(['0001-01-01T00:00:00.000000001Z','1969-12-31T23:59:59.999999999Z','1970-01-01T00:00:00.000000000Z','2024-02-29T23:59:59.123456789Z','9999-12-31T23:59:59.999999999Z'])('round-trips %s at nanosecond precision',value=>expect(instant(nanos(value))).toBe(value));
 it.each(['0000-01-01T00:00:00Z','2026-02-29T00:00:00Z','2026-04-31T00:00:00Z','2026-01-01T24:00:00Z','2026-01-01T00:00:60Z','2026-01-01T00:00:00.1234567890Z','2026-01-01T00:00:00+00:00','2026-01-01','+010000-01-01T00:00:00Z'])('rejects invalid/ambiguous instant %s',value=>expect(()=>nanos(value)).toThrow());
 it('normalizes fraction spelling without collapsing adjacent instants',()=>{
  expect(nanos('2026-01-01T00:00:00Z')).toBe(nanos('2026-01-01T00:00:00.000000000Z'));
  expect(nanos('2026-01-01T00:00:00.123456790Z')-nanos('2026-01-01T00:00:00.123456789Z')).toBe(1n);
 });
 it.each(SYNC_TYPES)('preserves complete %s payload and metadata',type=>{
  const raw=upsert(type),result=observation(type,raw,now);expect(result.payload).toEqual(raw.payload);expect(result.sourceModifiedNs).toBe(nanos(f.sourceModifiedAt));expect(result.sourceApp).toBe(f.sourceApp);
 });
 it('keeps fractional scalar values and unknown SDK integer codes without projection',()=>{
  expect(observation('WEIGHT',upsert('WEIGHT'),now).payload.weightKg).toBe(68.5123456789);
  expect(observation('SLEEP',upsert('SLEEP'),now).payload.stages[0].stageCode).toBe(2147483647);
  for(const [type,key,values]of [['WEIGHT','weightKg',[0,-1,1000.1,NaN,Infinity,'68']],['HEIGHT','heightCm',[0,300.1]],['STEPS','count',[-1,1.5,Number.MAX_SAFE_INTEGER+1]],['EXERCISE','exerciseTypeCode',[-1,2147483648]]])for(const value of values){const raw=upsert(type);raw.payload[key]=value;expect(()=>observation(type,raw,now)).toThrow();}
 });
 it('rejects nested unknown data, invalid order, overlap, bounds and future observations',()=>{
  const invalid=[];let raw=upsert('HEART_RATE');raw.payload.samples.reverse();invalid.push(['HEART_RATE',raw]);
  raw=upsert('HEART_RATE');raw.payload.samples=[];invalid.push(['HEART_RATE',raw]);
  raw=upsert('HEART_RATE');raw.payload.samples[0].bpm=1001;invalid.push(['HEART_RATE',raw]);
  raw=upsert('HEART_RATE');raw.payload.samples[0].note='private';invalid.push(['HEART_RATE',raw]);
  raw=upsert('SLEEP');raw.payload.stages.push({...raw.payload.stages[0]});invalid.push(['SLEEP',raw]);
  raw=upsert('STEPS');raw.payload.endTime=raw.payload.startTime;invalid.push(['STEPS',raw]);
  raw=upsert('WEIGHT');raw.sourceModifiedAt='2026-12-06T00:00:00Z';invalid.push(['WEIGHT',raw]);
  raw=upsert('HEIGHT');raw.payload.time='2026-12-06T00:00:00Z';invalid.push(['HEIGHT',raw]);
  raw=upsert('WEIGHT');raw.deviceSerial='private';invalid.push(['WEIGHT',raw]);
  for(const [type,value]of invalid)expect(()=>observation(type,value,now)).toThrow();
 });
 it('bounds and scopes envelopes while allowing empty success and visible source failures',()=>{
  expect(changes([])).toEqual([]);expect(changes([{changeId:randomUUID(),operation:'SKIP',sourceRecordId:'x',reason:'SOURCE_READ_FAILED'}])).toHaveLength(1);
  const one=upsert('WEIGHT');for(const value of [[one,one],Array.from({length:101},()=>upsert('WEIGHT')),[{...one,operation:'DELETE'}],[{...one,userId:randomUUID()}]])expect(()=>changes(value)).toThrow();
  expect(types(['WEIGHT','HEIGHT'])).toEqual(['HEIGHT','WEIGHT']);expect(()=>types(['WEIGHT','WEIGHT'])).toThrow();
  for(const value of ['',' ',' x','x ','\0','x'.repeat(256)])expect(()=>sourceId(value)).toThrow();expect(sourceId('CaseSensitive-ID')).toBe('CaseSensitive-ID');
  expect(pagination({})).toEqual({page:1,pageSize:20});for(const page of [1,'0',['1','2'],'01','1000001'])expect(()=>pagination({page})).toThrow();
 });
 it('hashes normalized timestamps and key order but preserves identifiers and sample order',()=>{
  const a={recordType:'WEIGHT',snapshotId:null,sequence:1,connectionVersion:1,changes:[upsert('WEIGHT')]};a.changes[0].payload.time='2026-12-01T03:00:00Z';
  const b=structuredClone(a);b.changes[0].payload.time='2026-12-01T03:00:00.000000000Z';expect(batchDigest(b)).toBe(batchDigest(a));b.changes[0].sourceRecordId='DIFFERENT';expect(batchDigest(b)).not.toBe(batchDigest(a));
 });
});
describe('bounded private ingress and account throttling',()=>{
 it('limits mutations per account including retries and resets after a minute; reads remain available',()=>{
  let time=0;const guard=new HealthSyncThrottleGuard({now:()=>new Date(time)}),headers={};
  const context=(method='POST',userId='a')=>({switchToHttp:()=>({getRequest:()=>({method,principal:{userId}}),getResponse:()=>({setHeader:(k,v)=>headers[k]=v})})});
  for(let i=0;i<60;i++)expect(guard.canActivate(context())).toBe(true);expect(()=>guard.canActivate(context())).toThrow();expect(headers['Retry-After']).toBe(60);expect(guard.canActivate(context('GET'))).toBe(true);expect(guard.canActivate(context('POST','b'))).toBe(true);time=60000;expect(guard.canActivate(context())).toBe(true);
 });
 it('caps pre-parser in-flight requests and releases a slot once on close/finish',()=>{
  const middleware=healthSyncIngress(),responses=[];let admitted=0;
  function invoke(url='/api/v1/health-sync/connections'){const r=new EventEmitter();r.headers={};r.setHeader=(k,v)=>r.headers[k]=v;r.status=code=>{r.code=code;return r;};r.json=value=>r.body=value;middleware({url},r,()=>admitted++);responses.push(r);return r;}
  for(let i=0;i<16;i++)invoke();const denied=invoke();expect(denied.code).toBe(429);expect(denied.headers['Cache-Control']).toBe('no-store');expect(denied.body.error.details).toBeNull();expect(invoke('/api/v1/health').code).toBeUndefined();responses[0].emit('close');responses[0].emit('finish');expect(invoke().code).toBeUndefined();expect(invoke().code).toBe(429);expect(admitted).toBe(18);
 });
});
