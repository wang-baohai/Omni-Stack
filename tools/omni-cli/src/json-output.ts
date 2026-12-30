/** CLI 统一结构化 JSON 输出信封（WP-H06-S01）。 */
export interface CliJsonFinding {
  code: string;
  file?: string;
  message: string;
}

export interface CliJsonEnvelope<T = unknown> {
  schemaVersion: 1;
  command: string;
  ok: boolean;
  exitCode: number;
  durationMs: number;
  summary: string;
  data?: T;
  findings?: CliJsonFinding[];
  nextActions?: string[];
}

export function formatCliJson<T>(
  command: string,
  ok: boolean,
  summary: string,
  options: {
    exitCode?: number;
    durationMs?: number;
    data?: T;
    findings?: CliJsonFinding[];
    nextActions?: string[];
  } = {},
): string {
  const envelope: CliJsonEnvelope<T> = {
    schemaVersion: 1,
    command,
    ok,
    exitCode: options.exitCode ?? (ok ? 0 : 1),
    durationMs: options.durationMs ?? 0,
    summary,
    ...(options.data !== undefined ? { data: options.data } : {}),
    ...(options.findings !== undefined ? { findings: options.findings } : {}),
    ...(options.nextActions !== undefined ? { nextActions: options.nextActions } : {}),
  };
  return JSON.stringify(envelope, null, 2);
}
