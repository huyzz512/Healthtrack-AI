import {historyInput} from '../dist/modules/health-data/health-data.input.js';
import {importedObservation,compareRows} from '../dist/modules/health-data/health-data.mapping.js';
import {heartSampleKey} from '../dist/modules/smart-alerts/hc-alerts.evaluator.js';
import {nanos} from '../dist/modules/health-sync/health-sync.input.js';
const from='2026-12-01T00:00:00Z',to='2026-12-02T00:00:00Z';
test('history validates coupled source bindings, date limits and category metrics',()=>{for(const input of [{from,to,connectionId:'x'},{from,to,sourceType:'USER_INPUT',sourceApp:'x'},{from,to,pageSize:'101'},{from,to,metric:'STEPS'},{from,to:from},{from,to:'2028-01-01T00:00:00Z'}])expect(()=>historyInput('body-metrics',input)).toThrow();expect(()=>historyInput('sleep',{from,to,metric:'SLEEP'})).toThrow();});
test('HR keeps exact source interval, selects [from,to), excludes future and normalizes nine digits',()=>{
 const q=historyInput('vital-signs',{from:'2026-12-01T01:00:00.000000001Z',to:'2026-12-01T01:00:01Z'}),samples=[{time:'2026-12-01T01:00:00Z',bpm:70},{time:'2026-12-01T01:00:00.000000001Z',bpm:71},{time:'2026-12-01T01:00:00.000000002Z',bpm:72},{time:'2026-12-01T01:00:01Z',bpm:73}];
 const row=importedObservation({id:'synthetic',connectionId:'owned',recordType:'HEART_RATE',eventStartNs:nanos(samples[0].time),eventEndNs:nanos(samples[3].time),payload:{samples},sourceApp:'example.synthetic',sourceDeviceType:null,version:1},q,nanos(samples[1].time));expect(row.summary).toEqual({sampleCount:4,selectedSampleCount:1,lastBpm:71,lastSampleTime:samples[1].time});expect(row.event.startTime).toBe('2026-12-01T01:00:00.000000000Z');expect(row.editable).toBe(false);
 expect(importedObservation({recordType:'HEART_RATE',eventStartNs:nanos(from),payload:{samples:[]}},q,nanos(to))).toBeNull();
});
test('sample identity normalizes equivalent spelling but distinguishes adjacent nanoseconds, ordinal and version',()=>{const id='synthetic';expect(heartSampleKey(id,1,0,from)).toBe(heartSampleKey(id,1,0,'2026-12-01T00:00:00.000000000Z'));for(const [version,ordinal,time]of [[2,0,from],[1,1,from],[1,0,'2026-12-01T00:00:00.000000001Z']])expect(heartSampleKey(id,1,0,from)).not.toBe(heartSampleKey(id,version,ordinal,time));});
test('ties have stable kind/id ordering while adjacent nanoseconds remain distinct',()=>{const a={kind:'HC_WEIGHT',id:'a',observedAt:'2026-12-01T00:00:00.000000001Z'},b={...a,id:'b'},c={...a,id:'c',observedAt:'2026-12-01T00:00:00.000000002Z'};expect([b,c,a].sort(compareRows).map(r=>r.id)).toEqual(['c','a','b']);});
