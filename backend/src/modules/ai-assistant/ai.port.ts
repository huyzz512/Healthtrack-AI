import { Injectable } from '@nestjs/common';
import type { AnalyticsQuery } from '../analytics/analytics.input.js';
export interface ConversationRow {
  id: string;
  userId: string;
  title: string | null;
  createdAt: Date;
  updatedAt: Date;
  deletedAt: Date | null;
  contractVersion: number | null;
  version: number;
  mode: string | null;
  historyPolicyVersion: string | null;
  historyGrantedAt: Date | null;
  providerPolicyVersion: string | null;
  creationKey: string | null;
  creationDigest: string | null;
  deletionKey: string | null;
  deletionDigest: string | null;
}
export interface ConsentRow {
  id: string;
  userId: string;
  type: 'AI_HEALTH_CONTEXT' | 'AI_MEDICAL_DOCUMENT' | 'AI_REPORT_SUMMARY';
  status: 'GRANTED' | 'REVOKED';
  version: string;
  grantedAt: Date | null;
  revokedAt: Date | null;
  createdAt: Date;
  updatedAt: Date;
  contractVersion: number | null;
  revision: number;
  providerPolicyVersion: string | null;
  allowedSections: unknown;
}
export interface ConsentEventRow {
  id: string;
  userId: string;
  consentId: string;
  revision: number;
  type: ConsentRow['type'];
  status: ConsentRow['status'];
  policyVersion: string;
  providerPolicyVersion: string | null;
  allowedSections: unknown;
  requestKey: string;
  requestDigest: string;
  createdAt: Date;
}
export interface MessageRow {
  id: string;
  userId: string | null;
  conversationId: string;
  turnId: string | null;
  role: 'USER' | 'ASSISTANT';
  content: string;
  contextCategories: string[];
  providerMessageId: string | null;
  createdAt: Date;
  contentFormat: string | null;
  contentKeyId: string | null;
}
export interface TurnRow {
  promptDigest: string;
  id: string;
  userId: string;
  conversationId: string | null;
  retryOfTurnId: string | null;
  retryNumber: number;
  contractVersion: number;
  version: number;
  requestKey: string;
  requestDigest: string;
  digestKeyId: string;
  mode: string;
  saveHistory: boolean;
  includeHistory: boolean;
  contextSelection: AnalyticsQuery | null;
  factDigest: string | null;
  contextAsOf: Date | null;
  consentId: string | null;
  consentRevision: number | null;
  providerPolicyVersion: string;
  historyPolicyVersion: string | null;
  status: string;
  generationNonce: string;
  conversationVersion: number | null;
  requestedFamilyId: string;
  authorizedUntil: Date;
  expiresAt: Date;
  createdAt: Date;
  startedAt: Date | null;
  completedAt: Date | null;
  dispatchedAt: Date | null;
  errorCode: string | null;
  provider: string;
  model: string;
  rateVersion: string;
  inputTokens: number | null;
  outputTokens: number | null;
  reservedMicroUsd: bigint;
  settledMicroUsd: bigint;
  usageCertain: boolean;
  dayWindow: string;
  monthWindow: string;
}
export interface UsageRow {
  id: string;
  scope: string;
  subject: string;
  userId: string | null;
  kind: string;
  window: string;
  count: number;
  reservedMicroUsd: bigint;
  settledMicroUsd: bigint;
  version: number;
  updatedAt: Date;
}
export interface AiRecords {
  lockProject(): Promise<void>;
  consents(owner: string): Promise<ConsentRow[]>;
  consent(owner: string): Promise<ConsentRow | null>;
  saveConsent(row: ConsentRow): Promise<void>;
  event(owner: string, type: ConsentRow['type'], key: string): Promise<ConsentEventRow | null>;
  addEvent(row: ConsentEventRow): Promise<void>;
  conversation(owner: string, id: string): Promise<ConversationRow | null>;
  conversationKey(owner: string, key: string): Promise<ConversationRow | null>;
  addConversation(row: ConversationRow): Promise<void>;
  changeConversation(row: ConversationRow, expected: number): Promise<boolean>;
  conversations(owner: string, page: number, size: number): Promise<{
    rows: ConversationRow[];
    total: number;
  }>;
  messages(owner: string, id: string, page: number, size: number): Promise<{
    rows: MessageRow[];
    total: number;
  }>;
  turnMessages(owner: string, id: string): Promise<MessageRow[]>;
  addMessages(rows: MessageRow[]): Promise<void>;
  turn(owner: string, id: string): Promise<TurnRow | null>;
  turnKey(owner: string, key: string): Promise<TurnRow | null>;
  addTurn(row: TurnRow): Promise<void>;
  changeTurn(row: TurnRow, expected: number): Promise<boolean>;
  recent(owner: string, conversation: string): Promise<TurnRow[]>;
  active(owner: string | null, now: Date): Promise<number>;
  stale(now: Date): Promise<TurnRow[]>;
  liveConversationTurns(owner: string, id: string | null): Promise<TurnRow[]>;
  retryChild(owner: string, id: string): Promise<TurnRow | null>;
  usage(id: string): Promise<UsageRow | null>;
  saveUsage(row: UsageRow): Promise<void>;
}
export abstract class AiRepository {
  abstract in(scope: object): AiRecords;
  abstract maintenance(now: Date): Promise<void>;
  abstract fail(id: string, owner: string, nonce: string, now: Date, code: string): Promise<void>;
}
@Injectable()
export class AiClock {
  now() { return new Date(); }
}
