import assert from 'node:assert/strict';
import {NestFactory} from '@nestjs/core';
import {AppModule} from '../dist/app.module.js';
import {configureApplication} from '../dist/app.setup.js';
import {FILE_STORAGE,PDF_RENDERER} from '../dist/infrastructure/providers/provider.tokens.js';
const app=await NestFactory.create(AppModule,{logger:false});configureApplication(app,{error(){}});
try{
 await app.listen(0,'127.0.0.1');const base=await app.getUrl(),health=await fetch(`${base}/api/v1/health`);assert.equal(health.status,200);assert.equal((await health.json()).data.database,'connected');
 const schema=await fetch(`${base}/api/docs-json`);assert.equal(schema.status,200);const api=await schema.json();
 const operations=[['/dashboard?date=2026-12-01&timezone=UTC','GET'],['/analytics/options','GET'],['/analytics/query','POST'],['/reports','POST'],['/reports','GET'],['/reports/80000000-0000-4000-8000-000000000001','GET'],['/reports/80000000-0000-4000-8000-000000000001/retry','POST'],['/reports/80000000-0000-4000-8000-000000000001/content','GET']];
 for(const [path,method]of operations){const r=await fetch(`${base}/api/v1${path}`,{method});assert.equal(r.status,401);assert.equal(r.headers.get('cache-control'),'no-store');await r.json();}
 assert.ok(api.paths['/api/v1/reports/{id}/content'].get.responses[200].content['application/pdf']);assert.equal(app.get(PDF_RENDERER).constructor.name,'PdfKitRenderer');assert.equal(await app.get(FILE_STORAGE).isAvailable(),true);
 console.log('Phase 8 real AppModule: database health, Swagger, eight private operations, pdfkit selection and private storage PASS. No user data created.');
}finally{await app.close();}
