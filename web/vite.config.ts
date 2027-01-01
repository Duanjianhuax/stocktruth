import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5180,
    host: '127.0.0.1',
    proxy: {
      '/erp': {
        target: 'http://127.0.0.1:28080',
        changeOrigin: true,
        // 页面路由 /erp/inventory 与接口 /erp/inventory 同路径：
        // 浏览器导航(Accept: text/html)交给 SPA，只有 XHR/fetch 才走后端
        bypass(req) {
          const accept = req.headers.accept || ''
          if (accept.includes('text/html')) return req.url
        }
      },
      '/oms': {
        target: 'http://127.0.0.1:28082',
        changeOrigin: true,
        // 同 /erp：页面路由 /oms 与接口 /oms/** 同前缀，导航交 SPA，XHR 才走后端
        bypass(req) {
          const accept = req.headers.accept || ''
          if (accept.includes('text/html')) return req.url
        }
      }
    }
  }
})
