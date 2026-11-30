import { readFile } from 'node:fs/promises';

const fixture=JSON.parse(await readFile(new URL('./fixtures/phase2-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const contract=await readFile(new URL('../../docs/governance/contract-changes/CCR-003-health-profile-medical-records.md',import.meta.url),'utf8');
const schema=api.components.schemas;

describe('Phase 2 candidate wire compatibility',()=>{
  it('keeps existing health/auth routes and describes all eight new owner-scoped operations',()=>{
    expect(api.paths['/api/v1/health'].get).toBeDefined();expect(api.paths['/api/v1/auth/login'].post).toBeDefined();
    for(const [path,methods] of [['/api/v1/health-profile',['get','patch']],['/api/v1/medical-records',['get','post']],['/api/v1/medical-records/{id}',['get','patch','delete']],['/api/v1/medical-records/{id}/content',['get']]]) {
      for(const method of methods) expect(api.paths[path][method].security).toEqual([{bearer:[]}]);
    }
  });
  it('matches candidate enums, file units and response fields in handoff fixtures',()=>{
    expect(schema.HealthProfileDto.properties.sex.enum).toEqual(fixture.healthSex);
    expect(schema.MedicalDocumentDto.properties.type.enum).toEqual(fixture.documentTypes);
    expect(schema.MedicalDocumentDto.properties.sizeBytes.maximum).toBe(fixture.maxFileBytes);
    expect(Object.keys(fixture.emptyProfile.data).sort()).toEqual(Object.keys(schema.HealthProfileDto.properties).sort());
    expect(Object.keys(fixture.document.data).sort()).toEqual(Object.keys(schema.MedicalDocumentDto.properties).sort());
    expect(schema.MedicalDocumentDto.properties.storageKey).toBeUndefined();expect(schema.MedicalDocumentDto.properties.userId).toBeUndefined();
  });
  it('distinguishes optional PATCH entry fields from complete response entries',()=>{
    expect(schema.ProfilePatchDto.required).toEqual(['expectedVersion']);
    expect(schema.NamedEntryInputDto.required).toEqual(['name']);expect(schema.MedicationEntryInputDto.required).toEqual(['name']);
    expect(schema.NamedEntryDto.required).toEqual(['name','notes']);
    expect(schema.MedicationEntryDto.required).toEqual(['name','notes','startDate','endDate']);
  });
  it('documents multipart file/header requirements, flat pagination and raw binary downloads',()=>{
    const upload=api.paths['/api/v1/medical-records'].post;
    expect(upload.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,schema:{format:'uuid'}});
    expect(upload.requestBody.content['multipart/form-data'].schema.$ref).toBe('#/components/schemas/DocumentUploadDto');
    expect(schema.DocumentUploadDto.required).toEqual(['title','type','file']);
    const params=api.paths['/api/v1/medical-records'].get.parameters;
    expect(params.map(p=>p.name).sort()).toEqual(['dateFrom','dateTo','page','pageSize','q','type']);
    expect(schema.DocumentListDto.properties.data.type).toBe('array');expect(schema.DocumentListDto.properties.meta.$ref).toBe('#/components/schemas/PageMetaDto');
    expect(api.paths['/api/v1/medical-records/{id}/content'].get.responses['200'].content['application/pdf'].schema).toEqual({type:'string',format:'binary'});
  });
  it('documents every error code needed by client fixtures without implying Android approval',()=>{
    for(const value of Object.values(fixture.errors)) expect(contract).toContain(value.code);
    expect(api.info.description).toContain('Android review pending');expect(fixture.status).toContain('Android review pending');
  });
});
