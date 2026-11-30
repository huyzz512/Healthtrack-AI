import { readFile } from 'node:fs/promises';
const fixture=JSON.parse(await readFile(new URL('./fixtures/phase3-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const contract=await readFile(new URL('../../docs/governance/contract-changes/CCR-004-body-metrics-vital-signs.md',import.meta.url),'utf8');
const schemas=api.components.schemas;

describe('approved Phase 3 wire contract',()=>{
  it('describes all ten Bearer operations without removing prior-phase paths',()=>{
    for(const path of ['/api/v1/health','/api/v1/auth/login','/api/v1/health-profile','/api/v1/medical-records'])expect(api.paths[path]).toBeDefined();
    for(const collection of ['body-metrics','vital-signs'])for(const [suffix,methods]of [['',['get','post']],['/{id}',['get','patch','delete']]])for(const method of methods) {
      const operation=api.paths[`/api/v1/${collection}${suffix}`][method];
      expect(operation.security).toEqual([{bearer:[]}]);
      for(const status of [400,401,403,404,409,410,413,422,503])expect(operation.responses[String(status)]).toBeDefined();
    }
  });
  it('matches complete response fixtures, provenance, nullable numeric fields and flat history',()=>{
    for(const [name,data,fields]of [['BodyMetricDto',fixture.body.data,['heightCm','weightKg','bmi']],['VitalSignDto',fixture.vital.data,['heartRateBpm','systolicMmHg','diastolicMmHg','bodyTemperatureCelsius','respiratoryRatePerMin','oxygenSaturationPercent']]]) {
      expect(Object.keys(schemas[name].properties).sort()).toEqual(Object.keys(data).sort());
      expect(schemas[name].properties.sourceType.enum).toEqual(fixture.sources);
      for(const field of fields)expect(schemas[name].properties[field]).toMatchObject({type:'number',nullable:true});
      for(const field of ['userId','idempotencyKey','creationDigest','deletedAt'])expect(schemas[name].properties[field]).toBeUndefined();
    }
    for(const name of ['BodyMetricsListDto','VitalSignsListDto']) {
      expect(schemas[name].properties.data.type).toBe('array');expect(schemas[name].properties.meta.$ref).toBe('#/components/schemas/MeasurementPageMetaDto');
    }
  });
  it('pins canonical technical units/ranges, sparse vital input and read-only BMI',()=>{
    expect(schemas.BodyMetricsCreateDto.required.sort()).toEqual(['heightCm','measuredAt','weightKg']);
    expect(schemas.VitalSignsCreateDto.required).toEqual(['measuredAt']);
    for(const [field,[minimum,maximum]]of Object.entries(fixture.limits)) {
      const owner=['heightCm','weightKg'].includes(field)?'BodyMetricsCreateDto':'VitalSignsCreateDto';
      expect(schemas[owner].properties[field]).toMatchObject({minimum,maximum});
      expect(schemas[owner].properties[field].type).toBe(['heartRateBpm','systolicMmHg','diastolicMmHg'].includes(field)?'integer':'number');
    }
    expect(schemas.BodyMetricsCreateDto.properties.bmi).toBeUndefined();expect(schemas.BodyMetricsPatchDto.properties.bmi).toBeUndefined();
    expect(schemas.VitalSignsCreateDto.properties.bodyTemperatureFahrenheit).toBeUndefined();
  });
  it('pins retry headers, expected versions, DELETE bodies and unambiguous history query names',()=>{
    for(const collection of ['body-metrics','vital-signs']) {
      const root=api.paths[`/api/v1/${collection}`],detail=api.paths[`/api/v1/${collection}/{id}`];
      expect(root.post.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,schema:{format:'uuid'}});
      expect(root.post.responses['201']).toBeDefined();
      expect(detail.delete.responses['204']).toBeDefined();expect(detail.delete.requestBody.content['application/json'].schema.$ref).toBe('#/components/schemas/MeasurementVersionDto');
      expect(root.get.parameters.map(p=>p.name).sort()).toEqual(['from','page','pageSize','sourceType','to',...(collection==='vital-signs'?['metric']:[])].sort());
    }
    expect(api.paths['/api/v1/vital-signs'].get.parameters.find(p=>p.name==='metric').schema.enum).toEqual(fixture.vitalMetrics);
    expect(schemas.BodyMetricsPatchDto.required).toEqual(['expectedVersion']);expect(schemas.VitalSignsPatchDto.required).toEqual(['expectedVersion']);
    expect(schemas.MeasurementVersionDto.required).toEqual(['expectedVersion']);
    for(const name of ['BodyMetricsCreateDto','BodyMetricsPatchDto','VitalSignsCreateDto','VitalSignsPatchDto']) {
      const pattern=new RegExp(schemas[name].properties.measuredAt.pattern);
      expect(pattern.test(fixture.bodyCreate.measuredAt)).toBe(true);
      expect(pattern.test('2026-11-01T00:00:00+00:00')).toBe(false);
      expect(pattern.test('2026-11-01T00:00:00.1234Z')).toBe(false);
    }
  });
  it('records both proposal approvals and all client errors without claiming runtime acceptance',()=>{
    expect(contract).toContain('APPROVED for implementation');
    for(const {code}of Object.values(fixture.errors))expect(contract).toContain(code);
    expect(fixture.status).toContain('runtime integration pending');
    expect(api.info.description).toContain('CCR-004 and DB-P3-001 approved');
  });
});
