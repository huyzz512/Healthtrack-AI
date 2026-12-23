import {readFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import {queryInput,windows} from '../dist/modules/analytics/analytics.input.js';
import {numericBucket,rational,rounded,goalCompletion} from '../dist/modules/analytics/analytics.math.js';
import {QueryBudget} from '../dist/common/analytics/source.js';
import {PdfFontAssets,PdfKitRenderer} from '../dist/infrastructure/providers/pdf/pdfkit.renderer.js';
import {validateEnvironment} from '../dist/config/environment.js';
import {create} from 'fontkit';
const now=new Date('2026-12-05T12:00:00Z');
const q={startDate:'2026-12-01',endDate:'2026-12-05',timezone:'UTC',sections:['NUTRITION','MOOD']};
const point=(id,value,at=1n,extra={})=>({id,at,value,valid:true,...extra});
const day={date:'2026-12-01',from:0n,to:100n,observedTo:100n};
const code=(work,expected)=>{try{work();throw new Error('Expected rejection');}catch(e){expect(e.getResponse?.().code).toBe(expected);}};
describe('approved Phase 8 query, time and exact observations',()=>{
 it('canonicalizes selected sections, source shapes and goal IDs without permissive extra fields',()=>{
  expect(queryInput({...q,sections:['MOOD','NUTRITION']})).toEqual(q);
  for(const value of [{...q,userId:'x'},{...q,bodySource:{sourceType:'USER_INPUT'}},{...q,sections:['MOOD','MOOD']},{...q,sections:['GOALS'],goalIds:[]},{...q,sections:['BODY_METRICS']},{...q,sections:['SLEEP']}])expect(()=>queryInput(value)).toThrow();
  expect(queryInput({...q,sections:['SLEEP'],sleepSource:{sourceType:'USER_INPUT'}}).sleepSource).toEqual({sourceType:'USER_INPUT'});
  expect(()=>queryInput({...q,includeAiSummary:true},true)).toThrow();expect(queryInput({...q,includeAiSummary:false},true)).toEqual(q);
 });
 it.each([{startDate:'2026-12-06'}, {startDate:'2026-02-30'}, {startDate:'0000-01-01'}, {startDate:'2025-12-01'}, {timezone:'+07:00'}, {timezone:'Invalid/Zone'}])('rejects invalid/too-long range or zone %j',change=>code(()=>queryInput({...q,...change}),'ANALYTICS_RANGE_INVALID'));
 it('uses calendar days for DST and supports a valid day immediately before a whole-day skip',()=>{
  for(const [date,hours]of [['2026-03-08',23],['2026-11-01',25]]){const w=windows(queryInput({...q,startDate:date,endDate:date,timezone:'America/New_York'}),now)[0];expect(w.to-w.from).toBe(BigInt(hours)*3600000000000n);}
  code(()=>queryInput({...q,startDate:'2011-12-30',endDate:'2011-12-30',timezone:'Pacific/Apia'}),'ANALYTICS_RANGE_INVALID');
  const prior=windows(queryInput({...q,startDate:'2011-12-29',endDate:'2011-12-29',timezone:'Pacific/Apia'}),now)[0];expect(prior.to-prior.from).toBe(86400000000000n);
 });
 it('clips observed time, preserves future null, and refuses unrepresentable final boundary',()=>{
  const w=windows(queryInput(q),new Date('2026-12-01T06:00:00Z'));expect(w[0].observedTo-w[0].from).toBe(21600000000000n);expect(w[1].observedTo).toBeNull();
  expect(queryInput({...q,startDate:'0001-01-01',endDate:'0001-01-01'}).startDate).toBe('0001-01-01');code(()=>queryInput({...q,startDate:'9999-12-31',endDate:'9999-12-31'}),'ANALYTICS_RANGE_INVALID');
 });
 it('computes sums and observation means from rationals rather than rounded daily values',()=>{
  const points=[point('a',0.1),point('b',0.2,2n)];const sum=numericBucket(day,points,'SUM'),mean=numericBucket(day,points,'MEAN');
  expect(sum.value).toBe(0.3);expect(mean.value).toBe(0.15);expect(mean.exactValue).toEqual({numerator:'3',denominator:'20'});expect(sum.latest).toBe(0.2);
  expect(rational(1e-7)).toEqual({n:1n,d:10000000n});expect(rounded(1n,8n)).toBe(0.13);expect(rounded(0n,1n)).toBe(0);
 });
 it('keeps absent/partial/conflicted and observed zero distinct with half-open ns membership',()=>{
  expect(numericBucket(day,[],'SUM').value).toBeNull();expect(numericBucket(day,[point('z',0)],'SUM').value).toBe(0);
  for(const b of [numericBucket(day,[],'SUM',[],false),numericBucket(day,[point('bad',1,1n,{valid:false})],'MEAN')]){expect(b.state).toBe('PARTIAL');expect(b.value).toBeNull();}
  expect(numericBucket(day,[point('a',1,1n,{conflicted:true})],'MEAN').state).toBe('CONFLICTED');expect(numericBucket(day,[point('edge',1,100n)],'MEAN').state).toBe('NO_DATA');
 });
 it('counts named moods and meals without mood scores or multiplying portions',()=>{
  const moods=numericBucket(day,[point('a',null,1n,{category:'HAPPY'}),point('b',null,2n,{category:'SAD'})],'COUNTS',['HAPPY','SAD']);expect(moods.value).toBeNull();expect(moods.counts).toEqual({HAPPY:1,SAD:1});expect(moods.latestMood).toBe('SAD');
  const food=numericBucket(day,[point('a',250,1n,{category:'LUNCH'})],'SUM',['LUNCH','DINNER']);expect(food.value).toBe(250);expect(food.counts).toEqual({LUNCH:1,DINNER:0});
 });
 it('uses exact achievement and only available goal periods as the completion denominator',()=>{
  const p=(state,n,target=1)=>({state,completionPercent:100,actualValue:1,targetValue:target,exactValue:n===null?null:{numerator:String(n),denominator:'100'}});
  expect(goalCompletion([p('AVAILABLE',99),p('AVAILABLE',100),p('NO_DATA',null),p('PARTIAL',null)])).toEqual({availablePeriods:2,achievedPeriods:1,completionPercent:50});expect(goalCompletion([]).completionPercent).toBeNull();
 });
 it('deduplicates bounded record/sample identity and fails instead of truncating',()=>{
  const budget=new QueryBudget();for(let i=0;i<100000;i++){budget.addRecord('x',String(i));budget.addRecord('x',String(i));}code(()=>budget.addRecord('x','100000'),'ANALYTICS_QUERY_LIMIT_EXCEEDED');
 });
});
function pdfModel(count=2){const bucket=numericBucket(day,[point('synthetic',68.5)],'MEAN');const series={metric:'weightKg',unit:'kg',source:{sourceType:'USER_INPUT'},aggregation:'MEAN',state:'AVAILABLE',summary:bucket,buckets:Array.from({length:count},(_,i)=>({...bucket,date:`2026-12-${String(i%30+1).padStart(2,'0')}`})),coverage:null};
 return {startDate:'2026-12-01',endDate:'2026-12-05',timezone:'Asia/Ho_Chi_Minh',from:'2026-11-30T17:00:00Z',to:'2026-12-05T17:00:00Z',observedTo:'2026-12-05T12:00:00Z',asOf:now.toISOString(),createdAt:now.toISOString(),goalCompletion:{availablePeriods:0,achievedPeriods:0,completionPercent:null},sections:[{section:'BODY_METRICS',state:'AVAILABLE',errorCode:null,series:[series],goalPeriods:[],observationCount:1,excludedCount:0}]};}
describe('approved local PDF renderer and font distribution',()=>{
 it('checks immutable font bytes, embedded Vietnamese glyphs, and a real multi-page PDF',async()=>{
  const manifest=JSON.parse(await readFile(new URL('../assets/fonts/manifest.json',import.meta.url),'utf8'));expect(manifest.release).toBe('NotoSans-v2.015');for(const asset of manifest.files){const b=await readFile(new URL('../assets/fonts/'+asset.name,import.meta.url));expect(createHash('sha256').update(b).digest('hex')).toBe(asset.sha256);}
  const font= create((await new PdfFontAssets().load()).regular);for(const char of 'Báo cáo sức khỏe, chỉ số cơ thể, thời lượng và mục tiêu')expect(font.hasGlyphForCodePoint(char.codePointAt(0))).toBe(true);
  const result=await new PdfKitRenderer(new PdfFontAssets()).render({documentId:'80000000-0000-4000-8000-000000000001',title:'Synthetic report',model:{...pdfModel(150),clinicalProfile:{birthDate:'1998-05-12',sex:'MALE',bloodType:'O+',allergies:[{name:'Penicillin',notes:'Phát ban nhẹ'}],medicalHistory:[{name:'Tăng huyết áp nhẹ',notes:null}],currentMedications:[{name:'Vitamin D3',notes:'1000 IU sau ăn sáng',startDate:'2026-01-01',endDate:null}],notes:'Liên hệ khẩn cấp: 0901234567'}}});const bytes=Buffer.from(result.bytes),raw=bytes.toString('latin1');expect(result.provider).toBe('pdfkit');expect(bytes.subarray(0,5).toString()).toBe('%PDF-');expect(raw).toContain('%%EOF');expect(raw).toContain('/ToUnicode');expect(raw).toContain('/FontFile2');expect((raw.match(/\/Type \/Page\b/g)??[]).length).toBeGreaterThan(1);expect(bytes.length).toBeLessThan(10000000);
 },30000);
 it('rejects missing/corrupt fonts, cancellation and over-page output without fallback',async()=>{
  const broken={load:async()=>{throw new Error('PDF_FONT_UNAVAILABLE');}};await expect(new PdfKitRenderer(broken).render({documentId:'synthetic',title:'',model:pdfModel()})).rejects.toThrow('PDF_FONT_UNAVAILABLE');
  const c=new AbortController();c.abort();await expect(new PdfKitRenderer(new PdfFontAssets()).render({documentId:'synthetic',title:'',model:pdfModel(),signal:c.signal})).rejects.toThrow('PDF_RENDER_ABORTED');
  await expect(new PdfKitRenderer(new PdfFontAssets()).render({documentId:'synthetic',title:'',model:pdfModel(16000)})).rejects.toThrow();
 },30000);
 it('keeps mock as default and accepts only explicit approved pdfkit option',()=>{
  expect(validateEnvironment({DATABASE_URL:'postgresql://synthetic@localhost/synthetic'}).PDF_PROVIDER).toBe('mock');expect(validateEnvironment({DATABASE_URL:'postgresql://synthetic@localhost/synthetic',PDF_PROVIDER:'pdfkit'}).PDF_PROVIDER).toBe('pdfkit');expect(()=>validateEnvironment({DATABASE_URL:'postgresql://synthetic@localhost/synthetic',PDF_PROVIDER:'remote'})).toThrow();
 });
});
