// 请求基址。H5 走 vite 代理（同源 /api）；小程序需填后端可访问域名。
// #ifdef MP-WEIXIN
export const BASE_URL = 'http://localhost:8080';
// #endif
// #ifndef MP-WEIXIN
export const BASE_URL = '';
// #endif

export const TOKEN_KEY = 'mf_token';
export const USER_ID_KEY = 'mf_user_id';
