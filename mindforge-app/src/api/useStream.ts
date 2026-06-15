import { BASE_URL, TOKEN_KEY, USER_ID_KEY } from './config';

/** 下行事件类型：除统一的 token/score/structure/done/error，业务流另有 reveal(角色)/outline(PPT)。 */
export type StreamEventName =
  | 'token'
  | 'score'
  | 'structure'
  | 'reveal'
  | 'outline'
  | 'done'
  | 'error';

export interface StreamEvent {
  seq: number;
  event: StreamEventName;
  data: any;
}

export interface StreamHandlers {
  onEvent: (e: StreamEvent) => void;
  onError?: (err: any) => void;
  onDone?: () => void;
}

export interface StreamOptions {
  /** 请求体（结构化/反向/揭晓等空体可省略）。 */
  payload?: any;
  /** §18.2 幂等键：重发不重调 LLM。 */
  idempotencyKey?: string;
  /** §18.2 断点续传：只回放 seq > lastSeq 的帧。 */
  lastSeq?: number;
}

/**
 * 统一流式抽象（§18.1 / §22）：屏蔽 SSE(H5) 与 WS(小程序 /ws/stream) 差异，
 * 对上层暴露同一回调签名。M1：H5 用 fetch 读 SSE 流；小程序端待 /ws/stream 服务就绪。
 */
export function useStream(path: string, opts: StreamOptions, handlers: StreamHandlers): void {
  // #ifdef H5
  streamH5Sse(path, opts, handlers);
  // #endif
  // #ifndef H5
  streamMpWs(path, opts, handlers);
  // #endif
}

// H5：POST + Server-Sent Events（fetch ReadableStream 解析）。
function streamH5Sse(path: string, opts: StreamOptions, h: StreamHandlers) {
  const token = uni.getStorageSync(TOKEN_KEY) || '';
  const userId = uni.getStorageSync(USER_ID_KEY) || 'u1';
  const url = BASE_URL + appendLastSeq(path, opts.lastSeq);
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Authorization: token ? `Bearer ${token}` : '',
    'X-User-Id': userId,
  };
  if (opts.idempotencyKey) headers['X-Idempotency-Key'] = opts.idempotencyKey;

  fetch(url, {
    method: 'POST',
    headers,
    body: JSON.stringify(opts.payload ?? {}),
  })
    .then(async (resp) => {
      // 非 2xx（如 429 配额、4xx 守卫）：解析后端 R<T> 错误体抛给 onError。
      if (!resp.ok) {
        let msg = `请求失败(${resp.status})`;
        try {
          const body = await resp.json();
          msg = body?.msg || msg;
        } catch {
          /* 非 JSON 错误体 */
        }
        uni.showToast({ title: msg, icon: 'none' });
        h.onError?.(new Error(msg));
        return;
      }
      if (!resp.body) {
        h.onDone?.();
        return;
      }
      const reader = resp.body.getReader();
      const decoder = new TextDecoder();
      let buf = '';
      // SSE 帧以空行分隔；逐帧解析 event/data。
      // eslint-disable-next-line no-constant-condition
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        buf += decoder.decode(value, { stream: true });
        const frames = buf.split('\n\n');
        buf = frames.pop() || '';
        for (const f of frames) {
          const ev = parseFrame(f);
          if (ev) h.onEvent(ev);
        }
      }
      h.onDone?.();
    })
    .catch((err) => {
      uni.showToast({ title: '网络异常', icon: 'none' });
      h.onError?.(err);
    });
}

function appendLastSeq(path: string, lastSeq?: number): string {
  if (lastSeq == null || lastSeq < 0) return path;
  return path + (path.includes('?') ? '&' : '?') + 'lastSeq=' + lastSeq;
}

function parseFrame(frame: string): StreamEvent | null {
  let event = 'token';
  let dataRaw = '';
  let id = 0;
  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) event = line.slice(6).trim();
    else if (line.startsWith('data:')) dataRaw += line.slice(5).trim();
    else if (line.startsWith('id:')) id = Number(line.slice(3).trim());
  }
  if (!dataRaw) return null;
  let data: any = dataRaw;
  if (dataRaw.startsWith('{') || dataRaw.startsWith('[')) {
    try {
      data = JSON.parse(dataRaw);
    } catch {
      /* 纯文本 token 保持原样 */
    }
  }
  return { seq: id, event: event as StreamEventName, data };
}

// 小程序：统一 WS 通道 /ws/stream（§18.1）。M1 服务端 WS 已起，此处先占位提示，待联调接入。
function streamMpWs(path: string, opts: StreamOptions, h: StreamHandlers) {
  console.warn('[useStream] 小程序端 /ws/stream 待联调接入', path, opts);
  h.onError?.(new Error('小程序流式通道待联调'));
}
