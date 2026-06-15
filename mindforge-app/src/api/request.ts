import { BASE_URL, TOKEN_KEY, USER_ID_KEY } from './config';

export interface R<T> {
  code: number;
  msg: string;
  data: T;
  traceId?: string;
}

/** 统一请求封装：注入 JWT/用户头、解包 R<T>、错误提示（§22）。 */
export function request<T>(
  url: string,
  options: { method?: 'GET' | 'POST' | 'PUT' | 'DELETE'; data?: any } = {}
): Promise<T> {
  const token = uni.getStorageSync(TOKEN_KEY) || '';
  const userId = uni.getStorageSync(USER_ID_KEY) || 'u1';
  return new Promise((resolve, reject) => {
    uni.request({
      url: BASE_URL + url,
      method: options.method || 'GET',
      data: options.data,
      header: {
        'Content-Type': 'application/json',
        Authorization: token ? `Bearer ${token}` : '',
        'X-User-Id': userId,
      },
      success: (res) => {
        const body = res.data as R<T>;
        if (res.statusCode >= 200 && res.statusCode < 300 && body.code === 0) {
          resolve(body.data);
        } else {
          uni.showToast({ title: body?.msg || '请求失败', icon: 'none' });
          reject(body);
        }
      },
      fail: (err) => {
        uni.showToast({ title: '网络异常', icon: 'none' });
        reject(err);
      },
    });
  });
}
