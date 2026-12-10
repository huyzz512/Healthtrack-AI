import assert from 'node:assert/strict';import {readFile,writeFile} from 'node:fs/promises';import dotenv from 'dotenv';import pg from 'pg';
dotenv.config({path:['.env','../.env'],quiet:true});
const mode=process.argv[2];assert.ok(['--before','--after'].includes(mode));
const schema=process.env.SYSTEM_HEALTH_VERIFY_SCHEMA??'public';assert.match(schema,/^(public|health_data_test_[a-f0-9]{32})$/);
const baseline=new URL(`../../tmp/system-health-migration-${schema}-baseline.json`,import.meta.url),client=new pg.Client({connectionString:process.env.DATABASE_URL,connectionTimeoutMillis:5000});
const quote=value=>{assert.match(value,/^[a-zA-Z_][a-zA-Z0-9_]*$/);return `"${value}"`;};
await client.connect();try{
 let tables;if(mode==='--before')tables=(await client.query("SELECT table_name::text AS name,array_agg(column_name::text ORDER BY ordinal_position) AS columns FROM information_schema.columns WHERE table_schema=$1 AND table_name<>'_prisma_migrations' GROUP BY table_name ORDER BY table_name",[schema])).rows;
 else tables=JSON.parse(await readFile(baseline,'utf8'));
 for(const table of tables){const value=(await client.query(`SELECT count(*)::text AS count,md5(coalesce(string_agg(md5(to_jsonb(r)::text),'' ORDER BY md5(to_jsonb(r)::text)),'')) AS hash FROM (SELECT ${table.columns.map(quote).join(',')} FROM ${quote(schema)}.${quote(table.name)}) r`)).rows[0];if(mode==='--before')Object.assign(table,value);else {assert.equal(value.count,table.count,`${table.name}: count changed`);assert.equal(value.hash,table.hash,`${table.name}: preexisting values changed`);}}
 if(mode==='--before')await writeFile(baseline,JSON.stringify(tables,null,2)+'\n');console.log(JSON.stringify({mode,preexistingTables:tables.length,preserved:mode==='--after',sensitiveValuesPrinted:false}));
}finally{await client.end();}
