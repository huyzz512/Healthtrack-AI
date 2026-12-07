import {bounds,createRule,matches,alertQuery,ALERT_POLICY} from '../dist/modules/smart-alerts/alerts.policy.js';
const code=c=>expect.objectContaining({response:expect.objectContaining({code:c})});
describe('personal threshold semantics',()=>{
 it.each([[null,50,100,false],[50,50,100,false],[100,50,100,false],[49,50,100,true],[101,50,100,true],[70,null,100,false],[30,null,100,false],[30,40,null,true]])('evaluates nullable value %s without treating equality as abnormal',(value,lower,upper,expected)=>{expect(matches(value,lower,upper)).toBe(expected);});
 it.each([['heartRateBpm',null,70.5],['bodyTemperatureCelsius',36.001,40],['heartRateBpm',100,100],['heartRateBpm',null,null],['heartRateBpm',undefined,100],['heartRateBpm',20,Infinity],['heartRateBpm','50',100]])('rejects invalid %s bounds',(m,l,u)=>{expect(()=>bounds(m,l,u)).toThrow(code('VALIDATION_FAILED'));});
 it('preserves decimal thresholds without rounding into a different rule',()=>{expect(bounds('bodyTemperatureCelsius',35.01,37.01)).toEqual({lower:35.01,upper:37.01});});
 it('rejects server-owned severity and source fields',()=>{for(const extra of [{severity:'CRITICAL'},{sourceType:'HEALTH_CONNECT'},{enabled:true}])expect(()=>createRule({metric:'heartRateBpm',lower:null,upper:100,policyVersion:ALERT_POLICY,notificationsEnabled:false,...extra})).toThrow(code('VALIDATION_FAILED'));});
 it('requires the current disclosure policy and explicit notification preference',()=>{expect(()=>createRule({metric:'heartRateBpm',lower:null,upper:100,policyVersion:'old',notificationsEnabled:false})).toThrow(code('SMART_ALERT_POLICY_CHANGED'));expect(()=>createRule({metric:'heartRateBpm',lower:null,upper:100,policyVersion:ALERT_POLICY})).toThrow(code('VALIDATION_FAILED'));});
 it('bounds pagination and rejects unknown or compound query values',()=>{for(const q of [{page:'0'},{pageSize:'101'},{page:['1','2']},{validity:'RESOLVED'},{ownerId:'x'}])expect(()=>alertQuery(q)).toThrow(code('VALIDATION_FAILED'));});
});
