import { Inject, Injectable } from '@nestjs/common';
import PDFDocument from 'pdfkit';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resourceError } from '../../../common/validation/health-input.js';
import type { AnalyticsResult, Series } from '../../../modules/analytics/analytics.service.js';
import type { PdfRenderer, PdfRenderRequest, RenderedPdf } from './pdf-renderer.js';
const FONT_DIR = new URL('../../../../assets/fonts/', import.meta.url);
@Injectable()
export class PdfFontAssets {
  private cached: Promise<{
    regular: Buffer;
    bold: Buffer;
  }> | null = null;
  load() { return this.cached ??= this.read(); }
  private async read() {
    const manifest = JSON.parse(await readFile(new URL('manifest.json', FONT_DIR), 'utf8')) as {
      files: {
        name: string;
        sha256: string;
        bytes: number;
      }[];
    };
    const get = async (name: string) => {
      const expected = manifest.files.find(f => f.name === name);
      if (!expected)
        throw new Error('PDF_FONT_UNAVAILABLE');
      const bytes = await readFile(new URL(name, FONT_DIR));
      if (bytes.length !== expected.bytes || createHash('sha256').update(bytes).digest('hex') !== expected.sha256)
        throw new Error('PDF_FONT_UNAVAILABLE');
      return bytes;
    };
    return { regular: await get('NotoSans-Regular.ttf'), bold: await get('NotoSans-Bold.ttf') };
  }
}
const STATES: Record<string, string> = {
  AVAILABLE: 'Có dữ liệu',
  NO_DATA: 'Chưa có dữ liệu',
  PARTIAL: 'Dữ liệu chưa đầy đủ',
  CONFLICTED: 'Dữ liệu chồng lấn/xung đột',
  SOURCE_UNAVAILABLE: 'Nguồn không khả dụng',
  OUTSIDE_RANGE: 'Ngoài thời gian áp dụng',
  LEGACY_UNSUPPORTED: 'Dữ liệu cũ chưa đủ cấu hình'
};
const SECTIONS: Record<string, string> = {
  BODY_METRICS: 'Chỉ số cơ thể',
  VITAL_SIGNS: 'Chỉ số sinh tồn',
  ACTIVITY: 'Vận động',
  NUTRITION: 'Dinh dưỡng',
  MOOD: 'Tâm trạng',
  GOALS: 'Mục tiêu',
  SLEEP: 'Giấc ngủ'
};
const METRICS: Record<string, string> = {
  heightCm: 'Chiều cao',
  weightKg: 'Cân nặng',
  bmi: 'BMI',
  heartRateBpm: 'Nhịp tim',
  systolicMmHg: 'Huyết áp tâm thu',
  diastolicMmHg: 'Huyết áp tâm trương',
  bodyTemperatureCelsius: 'Nhiệt độ cơ thể',
  respiratoryRatePerMin: 'Nhịp thở',
  oxygenSaturationPercent: 'SpO₂',
  steps: 'Số bước',
  activeMinutes: 'Phút vận động',
  workoutSessions: 'Số buổi tập',
  distanceMeters: 'Quãng đường',
  caloriesBurnedKcal: 'Calo tiêu hao',
  caloriesKcal: 'Năng lượng nạp vào',
  mood: 'Tâm trạng',
  sleepDurationMinutes: 'Thời lượng ngủ'
};
const AGGREGATIONS: Record<string, string> = {
  MEAN: 'Trung bình',
  SUM: 'Tổng',
  UNION: 'Tổng hợp',
  COUNT: 'Số lần',
  LATEST: 'Gần nhất'
};
const MOODS: Record<string, string> = {
  HAPPY: 'Vui vẻ',
  NORMAL: 'Bình thường',
  SAD: 'Buồn',
  STRESSED: 'Căng thẳng',
  ANXIOUS: 'Lo lắng'
};
const PERIODS: Record<string, string> = {
  DAILY: 'Hằng ngày',
  WEEKLY: 'Hằng tuần'
};
const formatIsoDate = (value: string | null | undefined): string => {
  if (!value) return 'Chưa khai báo';
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(value);
  return m ? `${m[3]}/${m[2]}/${m[1]}` : value;
};
const formatSource = (source: { sourceType: string; sourceApp?: string | null }): string => {
  if (source.sourceType === 'USER_INPUT') return 'Bạn tự nhập';
  if (source.sourceType === 'HEALTH_CONNECT') return source.sourceApp ? `Health Connect (${source.sourceApp})` : 'Health Connect';
  return source.sourceApp || 'Nguồn đồng bộ';
};
const text = (value: unknown) => Array.from(String(value ?? ''), c => c.codePointAt(0)! < 32 || c.codePointAt(0) === 127 ? ' ' : c).join('').normalize('NFC');
@Injectable()
export class PdfKitRenderer implements PdfRenderer {
  constructor(
    @Inject(PdfFontAssets)
    private readonly fonts: PdfFontAssets) { }
  async render(request: PdfRenderRequest): Promise<RenderedPdf> {
    const assets = await this.fonts.load();
    if (request.signal?.aborted)
      throw new Error('PDF_RENDER_ABORTED');
    const model = request.model as unknown as AnalyticsResult & {
      createdAt: string;
      goalCompletion: {
        availablePeriods: number;
        achievedPeriods: number;
        completionPercent: number | null;
      };
      clinicalProfile?: {
        birthDate: string | null;
        sex: string;
        bloodType: string | null;
        allergies: { name: string; notes: string | null }[];
        medicalHistory: { name: string; notes: string | null }[];
        currentMedications: { name: string; notes: string | null; startDate: string | null; endDate: string | null }[];
        notes: string | null;
      } | null;
    };
    const doc = new PDFDocument({
      size: 'A4',
      margin: 42,
      bufferPages: true,
      font: fileURLToPath(new URL('NotoSans-Regular.ttf', FONT_DIR)),
      info: {
        Title: 'Báo cáo HealthTrack AI',
        Author: 'HealthTrack AI',
        Subject: 'Bản tổng hợp dữ liệu ứng dụng',
        CreationDate: new Date(model.createdAt)
      }
    });
    doc.registerFont('Noto', assets.regular);
    doc.registerFont('NotoBold', assets.bold);
    doc.font('Noto');
    let pages = 1, length = 0;
    const chunks: Buffer[] = [];
    const aborted = () => doc.destroy(new Error('PDF_RENDER_ABORTED'));
    const output = new Promise<Buffer>((resolve, reject) => {
      const cleanup = () => request.signal?.removeEventListener('abort', aborted);
      doc.on('data', (chunk: Buffer) => {
        length += chunk.length;
        if (length > 10000000) {
          doc.destroy(resourceError(422, 'REPORT_TOO_LARGE'));
          return;
        }
        chunks.push(chunk);
      });
      doc.once('end', () => { cleanup(); resolve(Buffer.concat(chunks)); });
      doc.once('error', e => { cleanup(); reject(e); });
    });
    request.signal?.addEventListener('abort', aborted, { once: true });
    doc.on('pageAdded', () => {
      pages++;
      if (pages > 100)
        throw resourceError(422, 'REPORT_TOO_LARGE');
    });
    const line = (value: unknown, bold = false, size = 9) => {
      if (request.signal?.aborted)
        throw new Error('PDF_RENDER_ABORTED');
      doc.font(bold ? 'NotoBold' : 'Noto').fontSize(size).fillColor('#172B3A').text(text(value), { paragraphGap: 3 });
    };
    const space = (height: number) => {
      if (doc.y + height > doc.page.height - 55)
        doc.addPage();
    };
    try {
      line('Báo cáo HealthTrack AI', true, 18);
      line(`Khoảng ngày: ${formatIsoDate(model.startDate)} – ${formatIsoDate(model.endDate)}`);
      line(`Thời điểm tạo: ${formatIsoDate(model.createdAt)} · Dữ liệu ghi nhận đến: ${formatIsoDate(model.asOf)}`);
      line('Báo cáo ứng dụng, không phải chẩn đoán hoặc hồ sơ y tế được cơ sở y tế xác nhận.');
      line('Không có tóm tắt AI. Thiếu dữ liệu được giữ là thiếu; không suy diễn nguyên nhân bệnh lý.');
      doc.moveDown();
      if (model.clinicalProfile) {
        const profile = model.clinicalProfile;
        const hasClinicalData = Boolean(
          profile.bloodType ||
          profile.birthDate ||
          (profile.sex && profile.sex !== 'UNSPECIFIED') ||
          profile.allergies.length > 0 ||
          profile.currentMedications.length > 0 ||
          profile.medicalHistory.length > 0 ||
          profile.notes,
        );
        if (hasClinicalData) {
          space(95);
          line('Hồ sơ y tế cá nhân (Người dùng tự khai báo — hỗ trợ trao đổi khi đi khám)', true, 13);
          const sexLabel = profile.sex === 'FEMALE' ? 'Nữ' : profile.sex === 'MALE' ? 'Nam' : profile.sex === 'OTHER' ? 'Khác' : 'Chưa khai báo';
          line(`Nhóm máu: ${profile.bloodType ?? 'Chưa khai báo'} | Ngày sinh: ${formatIsoDate(profile.birthDate)} | Giới tính: ${sexLabel}`);
          if (profile.allergies.length > 0) {
            line(`Dị ứng (${profile.allergies.length}): ${profile.allergies.map(a => a.notes ? `${a.name} (${a.notes})` : a.name).join('; ')}`);
          } else {
            line('Dị ứng: Chưa khai báo');
          }
          if (profile.currentMedications.length > 0) {
            line(`Thuốc đang dùng (${profile.currentMedications.length}): ${profile.currentMedications.map(m => {
              const period = m.startDate || m.endDate ? ` [${m.startDate ? formatIsoDate(m.startDate) : '?'} → ${m.endDate ? formatIsoDate(m.endDate) : 'nay'}]` : '';
              return m.notes ? `${m.name}${period} — ${m.notes}` : `${m.name}${period}`;
            }).join('; ')}`);
          } else {
            line('Thuốc đang dùng: Chưa khai báo');
          }
          if (profile.medicalHistory.length > 0) {
            line(`Tiền sử bệnh / Bệnh nền: ${profile.medicalHistory.map(h => h.notes ? `${h.name} (${h.notes})` : h.name).join('; ')}`);
          }
          if (profile.notes) {
            line(`Ghi chú y tế / Liên hệ khẩn cấp: ${profile.notes}`);
          }
          doc.moveDown();
        }
      }
      for (const section of model.sections) {
        space(70);
        line(SECTIONS[section.section] ?? section.section, true, 14);
        line(STATES[section.state] ?? section.state);
        for (const series of section.series) {
          space(70);
          const metricName = METRICS[series.metric] ?? series.metric;
          const aggName = AGGREGATIONS[series.aggregation] ?? series.aggregation;
          line(`${metricName}${series.unit ? ` (${series.unit})` : ''} — ${aggName}`, true, 11);
          line(`Nguồn: ${formatSource(series.source)}`);
          line(`${STATES[series.state] ?? series.state}; số quan sát: ${series.summary.observationCount}; loại trừ: ${series.summary.excludedCount}`);
          line(series.summary.value === null ? 'Giá trị tổng hợp: chưa đủ dữ liệu tin cậy' : `Giá trị tổng hợp: ${series.summary.value} ${series.unit}; thấp nhất: ${series.summary.min ?? '—'}; cao nhất: ${series.summary.max ?? '—'}`);
          if (series.coverage) {
            const covState = (series.coverage as { state?: string }).state;
            line(`Phạm vi nguồn: ${text(covState ? (STATES[covState] ?? covState) : '')}`);
          }
          this.chart(doc, series, space);
          for (const bucket of series.buckets) {
            space(22);
            const value = bucket.counts ? Object.entries(bucket.counts).map(([k, v]) => `${MOODS[k] ?? k}: ${v}`).join(', ') : bucket.value === null ? '—' : `${bucket.value} ${series.unit}`;
            line(`${formatIsoDate(bucket.date)} | ${value} | ${STATES[bucket.state] ?? bucket.state}`, false, 8);
          }
          doc.moveDown();
        }
        if (section.section === 'GOALS') {
          const summary = model.goalCompletion;
          line(`Kỳ có tiến độ khả dụng: ${summary.availablePeriods}; kỳ đạt mục tiêu: ${summary.achievedPeriods}; tỷ lệ: ${summary.completionPercent === null ? 'Chưa có dữ liệu' : summary.completionPercent + '%'}`);
          for (const goal of section.goalPeriods) {
            space(35);
            line(`${formatIsoDate(goal.date)} | ${PERIODS[goal.period] ?? goal.period}`);
            line(`Thực tế ${goal.actualValue ?? '—'} / mục tiêu ${goal.targetValue} ${goal.unit}; ${STATES[goal.state] ?? goal.state}`);
          }
        }
      }
      const range = doc.bufferedPageRange();
      for (let i = 0; i < range.count; i++) {
        doc.switchToPage(range.start + i);
        doc.font('Noto').fontSize(8).text(`HealthTrack AI • ${i + 1}/${range.count}`, 42, doc.page.height - 25, { lineBreak: false });
      }
      doc.end();
    }
    catch (e) {
      doc.destroy(e instanceof Error ? e : new Error('PDF_RENDER_FAILED'));
    }
    return { bytes: await output, contentType: 'application/pdf', provider: 'pdfkit' };
  }
  private chart(doc: PDFKit.PDFDocument, series: Series, space: (height: number) => void) {
    const values = series.buckets.map(b => b.state === 'AVAILABLE' ? b.value : null), defined = values.filter((v): v is number => v !== null);
    if (!defined.length)
      return;
    space(100);
    const x = 42, y = doc.y + 5, w = doc.page.width - 84, h = 65, min = defined.reduce((a, b) => a < b ? a : b), max = defined.reduce((a, b) => a > b ? a : b), span = max === min ? 1 : max - min;
    doc.save().lineWidth(0.6).strokeColor('#B0BEC5').moveTo(x, y + h).lineTo(x + w, y + h).stroke();
    let previous = -2, previousX = 0, previousY = 0;
    doc.strokeColor('#176B67').lineWidth(1);
    values.forEach((v, i) => {
      if (v === null) {
        previous = -2;
        return;
      }
      const left = x + (values.length === 1 ? 0 : i / (values.length - 1) * w), top = y + h - (v - min) / span * h;
      if (previous === i - 1)
        doc.moveTo(previousX, previousY).lineTo(left, top).stroke();
      doc.circle(left, top, 1.3).fill('#176B67');
      previous = i;
      previousX = left;
      previousY = top;
    });
    doc.restore();
    doc.y = y + h + 12;
  }
}
