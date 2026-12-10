import { AlertsWorker } from '../dist/modules/smart-alerts/alerts.worker.js';
import { ReportsWorker } from '../dist/modules/reports/reports.worker.js';
import { AiMaintenance } from '../dist/modules/ai-assistant/ai.maintenance.js';
const clock = { now: () => new Date('2026-12-07T12:00:00Z') };
const deferred = () => { let resolve, reject; const promise = new Promise((a, b) => { resolve = a; reject = b; }); return { promise, resolve, reject }; };

test('alert ticks coalesce and shutdown waits for an in-flight evaluation', async () => {
  const gate = deferred(); let claimed = false, evaluations = 0;
  const repository = { async expiringOwners() { return []; }, async claimScan() {return null;}, async claim() { if (claimed) return null; claimed = true; return {}; } };
  const worker = new AlertsWorker(repository, { async evaluate() { evaluations++; await gate.promise; } }, clock);
  const first = worker.runOnce(); expect(worker.runOnce()).toBe(first);
  let stopped = false; const stop = worker.onModuleDestroy().then(() => { stopped = true; });
  await new Promise(resolve => setImmediate(resolve)); expect(evaluations).toBe(1); expect(stopped).toBe(false);
  gate.resolve(); await stop; expect(await first).toBe(1);
});
test('database failure does not permanently wedge the alert worker', async () => {
  let calls = 0;
  const worker = new AlertsWorker({ async expiringOwners() { if (++calls === 1) throw new Error('synthetic db outage'); return []; }, async claimScan() {return null;}, async claim() { return null; } }, {}, clock);
  await expect(worker.runOnce()).rejects.toThrow('synthetic db outage'); expect(await worker.runOnce()).toBe(0);
  await worker.onModuleDestroy();
});
test('report shutdown aborts generation and waits for its cancellation handler', async () => {
  const started = deferred(), gate = deferred(); let signal;
  const worker = new ReportsWorker({ async claim() { return { attempt: { leaseExpiresAt: new Date(clock.now().getTime() + 60000) } }; } }, {
    async generate(_job, value) { signal = value; signal.addEventListener('abort', () => gate.resolve(), { once: true }); started.resolve(); await gate.promise; },
  }, clock);
  const running = worker.runOnce(); expect(worker.runOnce()).toBe(running); await started.promise;
  await worker.onModuleDestroy(); expect(signal.aborted).toBe(true); expect(await running).toBe(true);
});
test('AI maintenance coalesces and recovers after a transient persistence outage', async () => {
  const gate = deferred(); let calls = 0;
  const worker = new AiMaintenance({ maintenance() { calls++; return calls === 1 ? gate.promise : Promise.resolve(); } }, clock);
  const first = worker.runOnce(); expect(worker.runOnce()).toBe(first);
  gate.reject(new Error('synthetic db outage')); await expect(first).rejects.toThrow();
  await worker.runOnce(); expect(calls).toBe(2); await worker.onModuleDestroy();
});
