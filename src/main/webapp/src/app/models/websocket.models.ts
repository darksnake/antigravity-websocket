export interface TopicMessage {
  id?: string;
  sender: string;
  content: string;
  timestamp?: string;
}

export interface NotificationMessage {
  id: string;
  title: string;
  message: string;
  serverTime: string;
  isoTimestamp: string;
  source: string;
  severity?: 'warning' | 'success' | 'error';
}

export interface RpcRequest {
  jsonrpc: '2.0';
  id: string;
  method: string;
  params: Record<string, unknown>;
}

export interface RpcError {
  code: number;
  message: string;
}

export interface RpcResponse<T = unknown> {
  jsonrpc: '2.0';
  id: string;
  result: T | null;
  error: RpcError | null;
  executedAt: string;
}

export interface RpcLogEntry {
  id: string;
  method: string;
  params: Record<string, unknown>;
  response?: RpcResponse;
  errorMessage?: string;
  durationMs: number;
  timestamp: string;
}

export type ConnectionState = 'connected' | 'connecting' | 'disconnected';
