import type { OpenAPIObject, ParameterObject, RequestBodyObject } from '@nestjs/swagger';
// Synthetic documentation examples only; never store local credentials here.
const bodyExamples: Record<string, unknown> = {
  AiFoodReferenceInputDto: { query: 'white rice cooked', accepted: true, policyVersion: 'meal-photo-v1' },
  WorkoutCreateDto: {
    activityType: 'WALKING',
    startedAt: '2026-12-01T03:00:00Z',
    durationSeconds: 1800,
    steps: 2500,
    distanceMeters: null,
    caloriesBurnedKcal: null,
    note: null
  },
  WorkoutPatchDto: { expectedVersion: 1, note: null },
  GoalCreateDto: {
    type: 'WORKOUT_SESSIONS',
    targetValue: 2,
    unit: 'SESSIONS',
    period: 'WEEKLY',
    timezone: 'Asia/Ho_Chi_Minh',
    startDate: '2026-12-01',
    endDate: null,
    source: { sourceType: 'USER_INPUT' },
    allowOverlap: false
  },
  GoalPatchDto: { expectedVersion: 1, targetValue: 3 },
  SuggestionCreateDto: {
    preferredActivityType: 'WALKING',
    requestedDurationMinutes: 20,
    intensity: 'LOW',
    needsProfessionalGuidance: false,
    activityGoalId: null
  },
  SuggestionPatchDto: { expectedVersion: 1, status: 'ACCEPTED' },
  ActivityVersionDto: { expectedVersion: 1 },
  SyncConnectionCreateDto: {
    installationId: '60000000-0000-4000-8000-000000000001',
    allowedDataTypes: ['WEIGHT', 'HEIGHT'],
    consentPolicyVersion: 'health-connect-upload-v1'
  },
  SyncConnectionPatchDto: { expectedVersion: 1, status: 'DISCONNECTED' },
  SyncBatchDto: {
    recordType: 'WEIGHT',
    connectionVersion: 1,
    sequence: 1,
    snapshotId: null,
    changes: [
      {
        changeId: '60000000-0000-4000-8000-000000000002',
        operation: 'UPSERT',
        sourceRecordId: 'synthetic-weight-001',
        sourceApp: 'example.synthetic.healthsource',
        sourceDeviceType: null,
        sourceModifiedAt: '2026-12-01T04:00:00.123456789Z',
        payload: { time: '2026-12-01T03:00:00.123456789Z', weightKg: 68.5123456789 },
      }
    ]
  },
  SyncSnapshotCreateDto: {
    recordType: 'WEIGHT',
    connectionVersion: 1,
    from: '2026-12-01T00:00:00Z',
    to: '2026-12-02T00:00:00Z'
  },
  SyncSnapshotCompleteDto: { connectionVersion: 1, expectedNextSequence: 2, action: 'COMPLETE', observedRecordCount: 1 },
  "RegisterDto": {
    "email": "person@example.test",
    "fullName": "Test Person",
    "password": "Example!234",
    "confirmPassword": "Example!234"
  },
  "LoginDto": {
    "email": "tester.phase1@example.com",
    "password": "REPLACE_WITH_LOCAL_TEST_PASSWORD"
  },
  "IdentityDto": {
    "email": "tester.phase1@example.com"
  },
  "VerifyOtpDto": {
    "challengeId": "11111111-1111-4111-8111-111111111111",
    "code": "123456"
  },
  "ChallengeIdDto": {
    "challengeId": "11111111-1111-4111-8111-111111111111"
  },
  "RefreshDto": {
    "refreshToken": "REPLACE_WITH_REFRESH_TOKEN_FROM_LOGIN"
  },
  "LogoutDto": {
    "scope": "CURRENT"
  },
  "ResetPasswordDto": {
    "challengeId": "REPLACE_WITH_RECOVERY_HANDLE",
    "code": "123456",
    "password": "Example!234",
    "confirmPassword": "Example!234"
  },
  "UpdateMeDto": {
    "fullName": "Local Backend Tester Updated"
  },
  "ProfilePatchDto": {
    "expectedVersion": 0,
    "birthDate": "2000-02-29",
    "sex": "UNSPECIFIED",
    "allergies": [
      {
        "name": "Example allergy",
        "notes": null
      }
    ],
    "currentMedications": [
      {
        "name": "Example medication",
        "startDate": "2026-11-01"
      }
    ]
  },
  "DocumentPatchDto": {
    "title": "Updated test document",
    "type": "LAB_RESULT",
    "documentDate": "2026-11-01"
  },
  "BodyMetricsCreateDto": {
    "heightCm": 170,
    "weightKg": 65,
    "measuredAt": "2026-11-01T00:00:00Z"
  },
  "BodyMetricsPatchDto": {
    "expectedVersion": 1,
    "weightKg": 70
  },
  "VitalSignsCreateDto": {
    "measuredAt": "2026-11-01T00:00:00Z",
    "heartRateBpm": 70
  },
  "VitalSignsPatchDto": {
    "expectedVersion": 1,
    "heartRateBpm": 75
  },
  "MeasurementVersionDto": {
    "expectedVersion": 1
  },
  "ReminderPatchDto": {
    "expectedVersion": 1,
    "title": "Updated test reminder"
  },
  "OccurrenceReportDto": {
    "reminderVersion": 1,
    "scheduledAt": "2026-11-29T08:00:00Z",
    "status": "COMPLETED",
    "actedAt": "2026-11-29T08:05:00Z"
  },
  "WaterIntakeCreateDto": {
    "amountMl": 250,
    "consumedAt": "2026-11-29T08:05:00Z"
  },
  "WaterIntakePatchDto": {
    "expectedVersion": 1,
    "amountMl": 300
  },
  "FoodCreateDto": {
    "foodName": "Synthetic rice",
    "portion": 1.5,
    "portionUnit": "SERVING",
    "caloriesKcal": 210.25,
    "mealType": "LUNCH",
    "consumedAt": "2026-11-30T05:00:00.000Z"
  },
  "FoodPatchDto": {
    "expectedVersion": 1,
    "caloriesKcal": 250
  },
  "MoodCreateDto": {
    "mood": "HAPPY",
    "note": null,
    "recordedAt": "2026-11-30T05:00:00.000Z"
  },
  "MoodPatchDto": {
    "expectedVersion": 1,
    "mood": "NORMAL",
    "note": null
  }
};
const reminderExamples: Record<string, unknown> = {
  "water": {
    "type": "WATER",
    "title": "Synthetic water",
    "timezone": "UTC",
    "startDate": "2026-01-01",
    "targetAmountMl": 2000,
    "schedule": {
      "kind": "WATER_INTERVAL",
      "weekdays": [
        1,
        2,
        3,
        4,
        5,
        6,
        7
      ],
      "startTime": "08:00",
      "endTime": "20:00",
      "intervalMinutes": 120
    }
  },
  "sleep": {
    "type": "SLEEP",
    "title": "Synthetic bedtime",
    "timezone": "UTC",
    "startDate": "2026-01-01",
    "schedule": {
      "kind": "SLEEP_DAILY",
      "weekdays": [
        1,
        2,
        3,
        4,
        5,
        6,
        7
      ],
      "bedtime": "22:00",
      "wakeTime": "06:00",
      "remindBeforeMinutes": 30
    }
  },
  "medication": {
    "type": "MEDICATION",
    "title": "Synthetic medication",
    "timezone": "UTC",
    "startDate": "2026-01-01",
    "schedule": {
      "kind": "MEDICATION_TIMES",
      "weekdays": [
        1,
        2,
        3,
        4,
        5,
        6,
        7
      ],
      "times": [
        "08:00",
        "20:00"
      ]
    },
    "medication": {
      "medicationName": "Synthetic medicine",
      "dosage": "User-prescribed text",
      "instructions": null
    }
  },
  "appointment": {
    "type": "APPOINTMENT",
    "title": "Synthetic appointment",
    "timezone": "UTC",
    "schedule": {
      "kind": "APPOINTMENT_ONCE",
      "remindBeforeMinutes": 0
    },
    "appointment": {
      "scheduledAt": "2026-12-01T08:00:00.000Z",
      "healthcareProvider": null,
      "location": null
    }
  }
};
/** Enrich documentation without changing request validation or runtime behavior. */
export function addSwaggerExamples(document: OpenAPIObject): void {
  const methods = ['get', 'post', 'patch', 'delete'] as const;
  for (const [path, item] of Object.entries(document.paths)) {
    if (!item)
      continue;
    for (const method of methods) {
      const operation = item[method];
      if (!operation)
        continue;
      const notes = ['Dữ liệu mẫu là dữ liệu giả để test. Bấm Try it out để sử dụng.'];
      if (path.includes('/health-sync/'))
        notes.push('CCR-008: source times preserve nanoseconds. Read all SDK pages before COMPLETE; a batch ACK alone is not completed sync. Use status.nextSequence and current connection.version. Read APIs are source-aware and do not project dashboard totals.');
      if (path.includes('/auth/'))
        notes.push('Thay các giá trị REPLACE_WITH bằng dữ liệu thật từ phiên test. OTP mock không gửi/hiển thị mã; mã 123456 chỉ minh họa, không phải mã dùng chung.');
      if (path.includes('{id}'))
        notes.push('id: lấy từ data.id của API tạo hoặc danh sách, không dùng Idempotency-Key.');
      for (const entry of operation.parameters ?? []) {
        if ('$ref' in entry)
          continue;
        const parameter = entry as ParameterObject;
        if (parameter.name === 'Idempotency-Key') {
          parameter.example = '73c08fb1-dc84-4c21-8ad5-6e970afd632b';
          parameter.description = (parameter.description ?? '') + ' UUID mẫu: tạo UUID mới cho mỗi bản ghi mới bằng PowerShell [guid]::NewGuid().ToString(). Khi gửi lại cùng thao tác, giữ nguyên key và body.';
        }
        const queries: Record<string, unknown> = {
          page: 1,
          pageSize: 20,
          date: '2026-11-30',
          timezone: 'Asia/Ho_Chi_Minh',
          startDate: '2026-11-01',
          endDate: '2026-11-30'
        };
        if (parameter.in === 'query' && parameter.name in queries)
          parameter.example = queries[parameter.name];
        if (parameter.in === 'query' && ['date', 'timezone', 'from', 'to'].includes(parameter.name)) {
          parameter.description = (parameter.description ?? '') + ' Chỉ nhập bộ lọc cần dùng. Với nhật ký ăn uống/tâm trạng: dùng date + timezone HOẶC from + to, không gửi đồng thời.';
        }
        if (parameter.in === 'path')
          parameter.description = (parameter.description ?? '') + ' Lấy ID thật từ response của API tạo/danh sách.';
      }
      const requestBody = operation.requestBody;
      if (requestBody && !('$ref' in requestBody)) {
        const body = requestBody as RequestBodyObject;
        for (const [contentType, media] of Object.entries(body.content)) {
          const schema = media.schema;
          if (!schema || !('$ref' in schema))
            continue;
          const name = schema.$ref.split('/').pop() ?? '';
          if (name === 'ReminderCreateDto') {
            media.examples = Object.fromEntries(Object.entries(reminderExamples).map(([key, value]) => [key, { summary: key, value }]));
            notes.push('Chọn loại nhắc nhở trong Examples. Với lịch hẹn, thay scheduledAt bằng thời điểm UTC trong tương lai.');
          }
          else if (contentType === 'application/json' && name in bodyExamples) {
            media.example = bodyExamples[name];
          }
          if (name.includes('Patch') || name === 'MeasurementVersionDto')
            notes.push('expectedVersion: dùng version mới nhất từ GET; hồ sơ chưa lưu có version 0. Version cũ trả 409.');
          if (name === 'OccurrenceReportDto')
            notes.push('Thay reminderVersion và các thời điểm bằng lần đến hạn thật của lịch đã lưu: scheduledAt phải khớp lịch/version có hiệu lực, scheduledAt <= actedAt <= hiện tại. Mẫu không tự tạo lần đến hạn.');
          if (name === 'DocumentUploadDto')
            notes.push('Chọn file PDF/JPG/PNG thật, tối đa 10.000.000 byte; title: Tài liệu test; type: LAB_RESULT; documentDate: 2026-11-01.');
        }
      }
      operation.description = [operation.description, ...notes].filter(Boolean).join('\n\n');
    }
  }
  const upload = document.components?.schemas?.DocumentUploadDto;
  if (upload && !('$ref' in upload)) {
    for (const [key, value] of Object.entries({ title: 'Tài liệu test', type: 'LAB_RESULT', documentDate: '2026-11-01' })) {
      const property = upload.properties?.[key];
      if (property && !('$ref' in property))
        property.example = value;
    }
  }
}
