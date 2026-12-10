import { Inject, Injectable } from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { AlertClock, AlertRepository, AlertSourceSink } from './alerts.port.js';
@Injectable()
export class AlertsSourceService extends AlertSourceSink {
  constructor(
    @Inject(AlertRepository)
    private readonly repository: AlertRepository,
    @Inject(AlertClock)
    private readonly clock: AlertClock) { super(); }
  async changed(scope: object, owner: string, id: string, version: number, type: 'CREATE' | 'UPDATE' | 'DELETE') {
    const r = this.repository.in(scope), now = this.clock.now();
    if (type !== 'CREATE')
      await r.invalidate(owner, { sourceId: id }, type === 'DELETE' ? 'SOURCE_DELETED' : 'SOURCE_CHANGED', now);
    await r.enqueue({
      id: randomUUID(),
      userId: owner,
      sourceId: id,
      sourceVersion: version,
      changeType: type,
      occurredAt: now,
      status: 'PENDING',
      attempts: 0,
      leaseToken: null,
      leaseUntil: null,
      completedAt: null,
      errorCode: null
    });
  }
  async importChanged(scope: object, owner: string, id: string, version: number, type: 'CREATE' | 'UPDATE' | 'DELETE', eligible: boolean) {
    const r = this.repository.in(scope), now = this.clock.now();
    if (type !== 'CREATE')
      await r.invalidate(owner, { sourceId: id, sourceKind: 'HC_HEART_RATE' }, type === 'DELETE' ? 'SOURCE_DELETED' : 'SOURCE_CHANGED', now);
    if (eligible && type !== 'DELETE')
      await r.enqueue({
        id: randomUUID(),
        userId: owner,
        sourceId: id,
        sourceVersion: version,
        sourceKind: 'HC_HEART_RATE',
        nextSampleIndex: 0,
        changeType: type,
        occurredAt: now,
        status: 'PENDING',
        attempts: 0,
        leaseToken: null,
        leaseUntil: null,
        completedAt: null,
        errorCode: null
      });
  }
  async importsAbsent(scope: object, owner: string, ids: string[]) {
    for (let i = 0; i < ids.length; i += 500)
      await this.repository.in(scope).invalidate(owner, { sourceIds: ids.slice(i, i + 500), sourceKind: 'HC_HEART_RATE' }, 'SOURCE_DELETED', this.clock.now());
  }
  async connectionChanged(scope: object, owner: string, connectionId: string) {
    await this.repository.in(scope).invalidate(owner, { connectionId, sourceKind: 'HC_HEART_RATE' }, 'SOURCE_UNAVAILABLE', this.clock.now());
  }
  async snapshotCompleted(scope: object, owner: string, connectionId: string, streamId: string, snapshotId: string) {
    await this.repository.in(scope).saveScan({
      id: randomUUID(),
      userId: owner,
      connectionId,
      streamId,
      snapshotId,
      recordType: 'HEART_RATE',
      afterRecordId: null,
      status: 'PENDING',
      attempts: 0,
      leaseToken: null,
      leaseUntil: null,
      completedAt: null,
      errorCode: null,
      createdAt: this.clock.now()
    }, true);
  }
}
