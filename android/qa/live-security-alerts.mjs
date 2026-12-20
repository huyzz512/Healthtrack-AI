import { randomUUID } from 'node:crypto';
import { check, expect, finish, fixture, key, login, remember, request, today, zone } from './live-support.mjs';

await login();
const secondary={email:'scope.'+Date.now()+'@example.test',password:'Scope!'+randomUUID().replaceAll('-','').slice(0,14)+'9Aa'};
await expect('OWNERSHIP register isolated secondary account','POST','auth/register',
    {...secondary,confirmPassword:secondary.password,fullName:'Hồ sơ kiểm tra phân quyền'},201,{anonymous:true});
const secondaryLogin=await expect('OWNERSHIP login secondary','POST','auth/login',secondary,200,{anonymous:true});
const token=secondaryLogin.data.accessToken;
for(const collection of ['body-metrics','vital-signs','food-entries','mood-entries','water-intakes','workouts','activity-goals','medical-records']){
    const id=fixture.created[collection]?.[0];
    if(!id)continue;
    await expect('OWNERSHIP blocks '+collection,'GET',collection+'/'+id,undefined,404,{token});
    const list=await expect('OWNERSHIP separate list '+collection,'GET',collection,undefined,200,{token});
    check('OWNERSHIP secondary has no '+collection,Array.isArray(list.data)&&list.data.length===0);
}
const document=fixture.created['medical-records']?.[0];
if(document)await expect('OWNERSHIP blocks private file content','GET','medical-records/'+document+'/content',undefined,404,{token});
await expect('AUTH secondary logout all','POST','auth/logout',{scope:'ALL'},204,{token});
await expect('AUTH rejects revoked secondary access','GET','users/me',undefined,401,{token});

const verification=await expect('OTP contact request accepted','POST','auth/contact-verification/request',{});
if(verification.data?.challengeId){
    await expect('OTP resend cooldown enforced','POST','auth/contact-verification/resend',{challengeId:verification.data.challengeId},429);
    await expect('OTP rejects malformed code','POST','auth/contact-verification/confirm',{challengeId:verification.data.challengeId,code:'abc'},400);
}
await expect('AUTH rejects invalid refresh token','POST','auth/refresh',{refreshToken:'invalid'},400,{anonymous:true});

const options=await expect('ALERT options','GET','smart-alerts/options');
const ruleData=[
    ['heartRateBpm',72],['systolicMmHg',125],['diastolicMmHg',85],
    ['bodyTemperatureCelsius',36.4],['respiratoryRatePerMin',15],['oxygenSaturationPercent',99],
];
const activeRules=[];
for(const [metric,upper] of ruleData){
    const rule=await expect('ALERT create personal rule '+metric,'POST','smart-alert-rules',
        {metric,lower:null,upper,policyVersion:options.data.policyVersion,notificationsEnabled:false},201,{key:key()});
    if(!rule.data?.id)continue;
    remember('smart-alert-rules',rule.data);
    check('ALERT new rule defaults disabled '+metric,rule.data.enabled===false&&rule.data.notificationsEnabled===false);
    if(['heartRateBpm','bodyTemperatureCelsius','respiratoryRatePerMin'].includes(metric)){
        const enabled=await expect('ALERT explicitly enable '+metric,'PATCH','smart-alert-rules/'+rule.data.id,
            {expectedVersion:rule.data.version,enabled:true,policyVersion:options.data.policyVersion},200,{key:key()});
        activeRules.push(enabled.data?.id);
    }
}
await new Promise(resolve=>setTimeout(resolve,1200));
const latest=await expect('ALERT writes fresh synthetic evidence','POST','vital-signs',{
    measuredAt:new Date().toISOString(),heartRateBpm:74,systolicMmHg:120,diastolicMmHg:78,
    bodyTemperatureCelsius:36.5,respiratoryRatePerMin:16,oxygenSaturationPercent:98,
},201,{key:key()});
remember('vital-signs',latest.data);
let alerts=[];
for(let attempt=0;attempt<12;attempt++){
    const response=await request('GET','smart-alerts');
    alerts=response.data??[];
    if(activeRules.every(id=>alerts.some(alert=>alert.ruleId===id)))break;
    await new Promise(resolve=>setTimeout(resolve,500));
}
check('ALERT worker creates three reference-only events',alerts.filter(item=>activeRules.includes(item.ruleId)).length===3);
check('ALERT has no clinical severity or background notification promise',alerts.every(item=>item.severity==='INFO'&&item.referenceOnly===true&&item.notificationEligibleAt===null));
for(const [index,status] of ['ACKNOWLEDGED','DISMISSED'].entries()){
    const alert=alerts.find(item=>item.ruleId===activeRules[index]);
    if(alert)await expect('ALERT status '+status,'PATCH','smart-alerts/'+alert.id,{expectedVersion:alert.version,status},200,{key:key()});
}

const reminderId=fixture.created.reminders?.[0];
if(reminderId){
    const reminder=await expect('REMINDER current detail','GET','reminders/'+reminderId);
    const paused=await expect('REMINDER pause','PATCH','reminders/'+reminderId,{expectedVersion:reminder.data.version,status:'PAUSED'});
    const resumed=await expect('REMINDER resume','PATCH','reminders/'+reminderId,{expectedVersion:paused.data.version,status:'ACTIVE'});
}

const dueMillis=Math.ceil((Date.now()+20000)/60000)*60000;
const formatter=new Intl.DateTimeFormat('en-GB',{timeZone:zone,hour:'2-digit',minute:'2-digit',hourCycle:'h23'});
const start=formatter.format(new Date(dueMillis)),end=formatter.format(new Date(dueMillis+120000));
if(end<=start)throw new Error('Choose a different run time for the temporary water schedule around midnight.');
const reminder=await expect('REMINDER temporary schedule create','POST','reminders',{
    type:'WATER',title:'Khung giờ bổ sung nước',timezone:zone,startDate:today,targetAmountMl:1000,
    schedule:{kind:'WATER_INTERVAL',weekdays:[1,2,3,4,5,6,7],startTime:start,endTime:end,intervalMinutes:1},
},201,{key:key()});
if(reminder.data?.id){
    console.log(JSON.stringify({stage:'waiting-for-valid-reminder-slot',seconds:Math.ceil((dueMillis-Date.now())/1000)}));
    await new Promise(resolve=>setTimeout(resolve,Math.max(0,dueMillis+200-Date.now())));
    const query=new URLSearchParams({date:today,timezone:zone});
    const before=await expect('WATER before valid occurrence','GET','water-intakes/summary?'+query);
    const body={reminderVersion:reminder.data.version,scheduledAt:new Date(dueMillis).toISOString(),status:'COMPLETED',actedAt:new Date().toISOString()};
    const occurrenceKey=key();
    const outcome=await expect('REMINDER records completed occurrence','POST','reminders/'+reminder.data.id+'/occurrences',body,201,{key:occurrenceKey});
    const replay=await expect('REMINDER occurrence idempotent replay','POST','reminders/'+reminder.data.id+'/occurrences',body,201,{key:occurrenceKey});
    check('REMINDER replay retains outcome',outcome.data?.id===replay.data?.id);
    const after=await expect('WATER after valid occurrence','GET','water-intakes/summary?'+query);
    check('REMINDER completion never invents water intake',before.data.totalAmountMl===after.data.totalAmountMl&&before.data.entryCount===after.data.entryCount);
    await expect('REMINDER delete own temporary schedule','DELETE','reminders/'+reminder.data.id,{expectedVersion:reminder.data.version},204);
}
finish('security-alerts');
