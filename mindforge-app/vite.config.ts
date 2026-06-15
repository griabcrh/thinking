import { defineConfig } from 'vite';
import uni from '@dcloudio/vite-plugin-uni';

// H5 本地联调代理到后端 8080（小程序端在 manifest/请求基址里配置）。
export default defineConfig({
  plugins: [uni()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: true },
    },
  },
});
