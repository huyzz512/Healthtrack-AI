export interface PutPrivateObjectRequest {
  readonly key: string;
  readonly body: Uint8Array;
  readonly contentType: string;
  readonly signal?: AbortSignal;
}

export interface PutPrivateObjectResult {
  readonly etag?: string;
}

export interface PrivateObject {
  readonly body: Uint8Array;
  readonly contentType?: string;
}

export interface GetPrivateObjectOptions {
  readonly signal?: AbortSignal;
  readonly maxBytes?: number;
}

export interface FileStorage {
  putPrivateObject(
    request: PutPrivateObjectRequest,
  ): Promise<PutPrivateObjectResult>;
  getPrivateObject(key: string, options?: GetPrivateObjectOptions): Promise<PrivateObject>;
  deletePrivateObject(key: string): Promise<void>;
  isAvailable(): Promise<boolean>;
}
