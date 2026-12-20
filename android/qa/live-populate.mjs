// Synthetic account only. These fixtures must never be copied into a patient's record.
import { check, dateAgo, expect, finish, fixture, instantAgo, key, login, refresh, remember, request, today, zone } from './live-support.mjs';

const session = await login(process.argv.includes('--register'));
await expect('AUTH current user', 'GET', 'users/me');
await expect('AUTH rejects anonymous access', 'GET', 'users/me', undefined, 401, { anonymous: true });
await refresh(session);

if (!process.argv.includes('--verify-only')) {
const profile = await expect('PROFILE initial read', 'GET', 'health-profile');
await expect('PROFILE update', 'PATCH', 'health-profile', {
    expectedVersion: profile.data.version, birthDate: '2000-04-12', sex: 'UNSPECIFIED', bloodType: null,
    allergies: [], medicalHistory: [], currentMedications: [],
    notes: 'Hồ sơ minh họa phục vụ trải nghiệm ứng dụng. Các số liệu trong hồ sơ này không phải dữ liệu của một bệnh nhân.',
});
await expect('PROFILE rejects stale version', 'PATCH', 'health-profile',
    { expectedVersion: profile.data.version, notes: 'Không ghi đè dữ liệu mới' }, 409);

const offsets = [28, 21, 14, 10, 7, 5, 4, 2, 1, 0];
const meals = [
    { foodName: 'Bánh mì trứng', portion: 1, portionUnit: 'SERVING', caloriesKcal: 360, mealType: 'BREAKFAST' },
    { foodName: 'Cơm gà và rau', portion: 1, portionUnit: 'SERVING', caloriesKcal: 580, mealType: 'LUNCH' },
    { foodName: 'Canh rau và cá hấp', portion: 1, portionUnit: 'SERVING', caloriesKcal: 420, mealType: 'DINNER' },
];
for (const [index, days] of offsets.entries()) {
    const body = await expect('BODY create day ' + days, 'POST', 'body-metrics',
        { heightCm: 172, weightKg: Number((69 - index * 0.08).toFixed(2)), measuredAt: instantAgo(days) }, 201, { key: key() });
    remember('body-metrics', body.data);
    const vital = await expect('VITAL create day ' + days, 'POST', 'vital-signs', {
        measuredAt: instantAgo(days), heartRateBpm: 68 + index % 6, systolicMmHg: 116 + index % 5,
        diastolicMmHg: 74 + index % 4, bodyTemperatureCelsius: 36.5, respiratoryRatePerMin: 16, oxygenSaturationPercent: 98,
    }, 201, { key: key() });
    remember('vital-signs', vital.data);
    for (const [mealIndex, meal] of meals.entries()) {
        if (days === 0 && mealIndex === 2) continue;
        const food = await expect('FOOD create day ' + days + ' meal ' + mealIndex, 'POST', 'food-entries',
            { ...meal, consumedAt: instantAgo(days, [7, 12, 19][mealIndex]) }, 201, { key: key() });
        remember('food-entries', food.data);
    }
    const mood = await expect('MOOD create day ' + days, 'POST', 'mood-entries', {
        mood: ['NORMAL', 'HAPPY', 'NORMAL', 'STRESSED', 'HAPPY'][index % 5],
        note: ['Một ngày sinh hoạt đều đặn', 'Đi dạo và nghỉ ngơi', 'Hoàn thành công việc trong ngày'][index % 3],
        recordedAt: instantAgo(days, 12),
    }, 201, { key: key() });
    remember('mood-entries', mood.data);
    const workout = await expect('ACTIVITY create day ' + days, 'POST', 'workouts', {
        activityType: index % 3 === 0 ? 'CYCLING' : 'WALKING', startedAt: instantAgo(days, 6),
        durationSeconds: 1500 + (index % 3) * 300, distanceMeters: 2200 + index * 100,
        caloriesBurnedKcal: 110 + index * 5, steps: index % 3 === 0 ? null : 3000 + index * 120,
        note: ['Dạo quanh công viên', 'Vận động nhẹ buổi sáng', 'Đi bộ sau giờ làm'][index % 3],
    }, 201, { key: key() });
    remember('workouts', workout.data);
    const water = await expect('WATER create day ' + days, 'POST', 'water-intakes',
        { amountMl: 350 + index % 3 * 100, consumedAt: instantAgo(days, 9) }, 201, { key: key() });
    remember('water-intakes', water.data);
}
console.log(JSON.stringify({ stage: 'history-populated', collections: Object.fromEntries(Object.entries(fixture.created).map(([name, ids]) => [name, ids.length])) }));

const common = { timezone: zone, startDate: dateAgo(28), status: 'ACTIVE', endDate: null };
for (const reminder of [
    { ...common, type: 'WATER', title: 'Uống nước trong ngày', targetAmountMl: 2000,
        schedule: { kind: 'WATER_INTERVAL', weekdays: [1,2,3,4,5,6,7], startTime: '08:00', endTime: '21:00', intervalMinutes: 120 } },
    { ...common, type: 'SLEEP', title: 'Chuẩn bị nghỉ ngơi',
        schedule: { kind: 'SLEEP_DAILY', weekdays: [1,2,3,4,5,6,7], bedtime: '22:30', wakeTime: '06:30', remindBeforeMinutes: 30 } },
    { ...common, type: 'MEDICATION', title: 'Lịch dùng thuốc đã khai báo', status: 'PAUSED',
        medication: { medicationName: 'Mục nhắc dùng thuốc', dosage: null, instructions: null },
        schedule: { kind: 'MEDICATION_TIMES', weekdays: [1,2,3,4,5,6,7], times: ['08:00'] } },
    { type: 'APPOINTMENT', title: 'Trao đổi kế hoạch sinh hoạt', timezone: zone,
        schedule: { kind: 'APPOINTMENT_ONCE', remindBeforeMinutes: 60 },
        appointment: { scheduledAt: new Date(Date.now() + 3 * 86400000).toISOString(), healthcareProvider: null, location: null } },
]) {
    const result = await expect('REMINDER create ' + reminder.type, 'POST', 'reminders', reminder, 201, { key: key() });
    remember('reminders', result.data);
}
for (const [type, targetValue, unit, period] of [
    ['ACTIVE_MINUTES', 30, 'MINUTES', 'DAILY'], ['WORKOUT_SESSIONS', 3, 'SESSIONS', 'WEEKLY'],
    ['DISTANCE', 3000, 'METERS', 'DAILY'], ['STEPS', 6000, 'STEPS', 'DAILY'], ['CALORIES_BURNED', 250, 'KCAL', 'DAILY'],
]) {
    const goal = await expect('GOAL create ' + type, 'POST', 'activity-goals', {
        type, targetValue, unit, period, timezone: zone, startDate: dateAgo(28), source: { sourceType: 'USER_INPUT' },
    }, 201, { key: key() });
    if (goal.data) {
        remember('activity-goals', goal.data);
        await expect('GOAL progress ' + type, 'GET', 'activity-goals/' + goal.data.id + '/progress?date=' + today);
        await expect('GOAL revisions ' + type, 'GET', 'activity-goals/' + goal.data.id + '/revisions');
    }
}
const recommendation = await expect('RECOMMENDATION create', 'POST', 'exercise-recommendations', {
    preferredActivityType: 'WALKING', requestedDurationMinutes: 20, intensity: 'LOW',
    needsProfessionalGuidance: false, activityGoalId: null,
}, 201, { key: key() });
if (recommendation.data) {
    remember('exercise-recommendations', recommendation.data);
    await expect('RECOMMENDATION accept', 'PATCH', 'exercise-recommendations/' + recommendation.data.id,
        { expectedVersion: recommendation.data.version, status: 'ACCEPTED' });
}

}
const query = { startDate: dateAgo(29), endDate: today, timezone: zone };
for (const path of ['body-metrics','vital-signs','food-entries','mood-entries','water-intakes','workouts',
    'activity-goals','reminders','reminder-occurrences','exercise-recommendations','medical-records',
    'health-sync/connections','ai/consents','ai/conversations','smart-alert-rules','smart-alerts','reports',
    'activity/sources','analytics/options','ai/options','smart-alerts/options']) {
    await expect('LIST ' + path, 'GET', path);
}
await expect('WATER daily summary', 'GET', 'water-intakes/summary?' + new URLSearchParams({ date: today, timezone: zone }));
await expect('FOOD daily summary', 'GET', 'food-entries/summary?' + new URLSearchParams({ date: today, timezone: zone }));
await expect('MOOD trends', 'GET', 'mood-entries/trends?' + new URLSearchParams(query));
await expect('ACTIVITY history', 'GET', 'activity/history?' + new URLSearchParams({ from: instantAgo(29,0), to: new Date().toISOString() }));
await expect('ACTIVITY summary', 'GET', 'activity/summary?' + new URLSearchParams({ from: instantAgo(29,0), to: new Date().toISOString(), sourceType: 'USER_INPUT' }));
await expect('DASHBOARD aggregated', 'GET', 'dashboard?' + new URLSearchParams({ date: today, timezone: zone }));
for (const days of [7,30]) {
    const analytics = await expect('ANALYTICS range ' + days, 'POST', 'analytics/query', {
        ...query, startDate: dateAgo(days - 1), sections: ['BODY_METRICS','VITAL_SIGNS','ACTIVITY','NUTRITION','MOOD','GOALS'],
        bodySource: {sourceType:'USER_INPUT'}, vitalsSource: {sourceType:'USER_INPUT'}, activitySource: {sourceType:'USER_INPUT'},
        goalIds: fixture.created['activity-goals'],
    });
    if (analytics.status === 200) check('ANALYTICS has all six requested sections ' + days, analytics.data.sections.length === 6);
}
await expect('ANALYTICS rejects unselected source', 'POST', 'analytics/query',
    { ...query, sections: ['BODY_METRICS'] }, 400);
console.log(JSON.stringify({ stage: 'population-complete', collections: Object.fromEntries(Object.entries(fixture.created).map(([name, ids]) => [name, ids.length])) }));
finish(process.argv.includes('--verify-only') ? 'populate-verify' : 'populate');
