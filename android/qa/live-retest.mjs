import { check, dateAgo, expect, finish, key, login, request, today, zone } from './live-support.mjs';
await login();
const range={startDate:dateAgo(6),endDate:today,timezone:zone};
await expect('ANALYTICS rejects unselected source','POST','analytics/query',{...range,sections:['BODY_METRICS']},400);
const report=await expect('REPORT create requested snapshot','POST','reports',{...range,sections:['NUTRITION','MOOD'],includeAiSummary:false},202,{key:key()});
if(report.data?.id)await expect('REPORT retrieve accepted request','GET','reports/'+report.data.id);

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
finish('retest');
