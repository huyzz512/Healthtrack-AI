import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { randomBytes, randomUUID } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import dotenv from 'dotenv';
import pg from 'pg';
import { PrismaPg } from '@prisma/adapter-pg';
import { Test } from '@nestjs/testing';
import { ConfigService } from '@nestjs/config';
import { PrismaClient } from '../dist/generated/prisma/client.js';
import { PrismaService } from '../dist/infrastructure/database/prisma.service.js';
import { AppModule } from '../dist/app.module.js';
import { AuthApplicationService } from '../dist/modules/auth/auth.service.js';
import { AuthCrypto } from '../dist/modules/auth/auth.crypto.js';
import { FILE_STORAGE, OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({ path: ['.env', '../.env'], quiet: true });
const connectionString = process.env.PHASE2_TEST_DATABASE_URL ?? process.env.DATABASE_URL;
if (!connectionString) throw new Error('An explicit test database URL is required; credentials are never logged.');
const schema = `phase2_storage_${randomUUID().replaceAll('-', '')}`;
assert.match(schema, /^phase2_storage_[a-f0-9]{32}$/);
let app, db, base, token, foreign, documentId, realStorage, storageConfig;
const bytes = Buffer.from('%PDF-1.7\nSynthetic Phase 2 private storage check\n%%EOF');
const key = randomUUID(), deliveries = new Map();

before(async () => {
  const setup = new pg.Client({ connectionString, connectionTimeoutMillis: 5000 }); await setup.connect();
  try {
    await setup.query(`CREATE SCHEMA "${schema}"`); await setup.query(`SET search_path TO "${schema}"`);
    for (const entry of (await readdir(new URL('../prisma/migrations/', import.meta.url), { withFileTypes:true })).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))) {
      await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
    }
  } finally { await setup.end(); }
  db = new PrismaClient({ adapter:new PrismaPg({connectionString,max:5},{schema}) });
  const crypto = new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
  const module=await Test.createTestingModule({imports:[AppModule]})
    .overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto)
    .overrideProvider(OTP_PROVIDER).useValue({async deliver(request){deliveries.set(request.challengeId,request);return {accepted:true,provider:'test-only'};}}).compile();
  app=module.createNestApplication({logger:false});configureApplication(app,{error(){}});await app.listen(0,'127.0.0.1');base=await app.getUrl();
  realStorage=module.get(FILE_STORAGE);storageConfig=module.get(ConfigService);
  const auth=module.get(AuthApplicationService); module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');
  async function active(){
    const email=`storage-${randomUUID()}@example.test`,password='StorageTesting!234';
    const {challenge}=await auth.register({email,fullName:'Synthetic Storage User',password,confirmPassword:password});
    await auth.verifyOtp(challenge.challengeId,deliveries.get(challenge.challengeId).code);return (await auth.login({email,password})).accessToken;
  }
  token=await active();foreign=await active();
},{timeout:30000});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Real-storage synthetic schema retained: ${schema}; test document/object retained privately for inspection.`);});
async function upload(){
  const form=new FormData();form.append('title','Synthetic private storage check');form.append('type','OTHER');form.append('file',new Blob([bytes],{type:'application/pdf'}),'synthetic.pdf');
  const response=await fetch(`${base}/api/v1/medical-records`,{method:'POST',headers:{Authorization:`Bearer ${token}`,'Idempotency-Key':key},body:form});
  const body=await response.json();assert.equal(response.status,201);return body.data;
}
test('real HTTP upload and authorized download round-trip through PostgreSQL and Silo/S3',async()=>{
  const document=await upload();documentId=document.id;
  assert.equal(document.sizeBytes,bytes.length);assert.equal(document.storageKey,undefined);
  const response=await fetch(`${base}/api/v1/medical-records/${documentId}/content`,{headers:{Authorization:`Bearer ${token}`}});
  assert.equal(response.status,200);assert.equal(response.headers.get('cache-control'),'no-store');
  assert.deepEqual(Buffer.from(await response.arrayBuffer()),bytes);
  const stored=await db.medicalDocument.findUnique({where:{id:documentId}});
  const endpoint=`${storageConfig.get('MINIO_USE_SSL')?'https':'http'}://${storageConfig.get('MINIO_ENDPOINT')}:${storageConfig.get('MINIO_PORT')}`;
  const anonymous=await fetch(`${endpoint}/${encodeURIComponent(storageConfig.get('MINIO_BUCKET'))}/${stored.storageKey}`);
  assert.equal(anonymous.status,403);await anonymous.text();
});
test('real-storage retry returns one resource and foreign/unauthenticated downloads fail',async()=>{
  assert.equal((await upload()).id,documentId);
  const denied=await fetch(`${base}/api/v1/medical-records/${documentId}/content`,{headers:{Authorization:`Bearer ${foreign}`}});assert.equal(denied.status,404);
  const publicAccess=await fetch(`${base}/api/v1/medical-records/${documentId}/content`);assert.equal(publicAccess.status,401);
});
test('soft deletion blocks real-storage downloads without purging the private object',async()=>{
  const removed=await fetch(`${base}/api/v1/medical-records/${documentId}`,{method:'DELETE',headers:{Authorization:`Bearer ${token}`}});assert.equal(removed.status,204);
  const response=await fetch(`${base}/api/v1/medical-records/${documentId}/content`,{headers:{Authorization:`Bearer ${token}`}});assert.equal(response.status,404);
  const stored=await db.medicalDocument.findUnique({where:{id:documentId}});assert.ok(stored.deletedAt);
  assert.deepEqual(Buffer.from((await realStorage.getPrivateObject(stored.storageKey)).body),bytes);
});
