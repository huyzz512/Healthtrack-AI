export interface AICompletionRequest {
  readonly prompt: string;
  readonly mealPhoto?: { imageBase64: string; policyVersion: string; accepted: true };
  readonly minimizedContext?: Readonly<Record<string, unknown>>;
  readonly consentReference?: string;
  readonly mode?: 'GENERAL'|'HEALTH_CONTEXT'|'PERSONAL_SUMMARY';
  readonly messages?: readonly {role:'user'|'assistant';content:string}[];
  readonly signal?: AbortSignal;
}

export interface AICompletionResponse {
  readonly content: string;
  readonly model: string;
  readonly provider: string;
  readonly usage?: {inputTokens:number;outputTokens:number}|null;
}

export interface AIProvider {
  validate?(request: AICompletionRequest): void;
  complete(request: AICompletionRequest): Promise<AICompletionResponse>;
}
