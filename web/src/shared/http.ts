import axios from 'axios'
import { ref } from 'vue'
import { ElMessage } from 'element-plus'

// 演示环境只读：
// - 初值取构建期标志（npm run build 时由 .env.production 注入 VITE_READONLY=true）
// - 运行时兜底：任意写请求若回 405，即视为只读并自动置灰（忘了带标志也不会整页报错）
export const isReadonly = ref(import.meta.env.VITE_READONLY === 'true')

const READONLY_MSG = '演示环境只读，写操作已关闭'

// 只读拦截产生的错误：拦截器已经弹过专属提示，各 catch 不要再弹通用错误
export class ReadonlyError extends Error {
  isReadonly = true
  constructor() {
    super(READONLY_MSG)
    this.name = 'ReadonlyError'
  }
}

// Vite 代理 /erp 到本地后端 28080
export const http = axios.create({ baseURL: '/', timeout: 15000 })

http.interceptors.response.use(
  (r) => r.data,
  (e) => {
    // 网关对写请求一律 405：置只读、弹专属提示，仍 reject（不吞）
    if (e.response?.status === 405) {
      isReadonly.value = true
      ElMessage.warning(READONLY_MSG)
      return Promise.reject(new ReadonlyError())
    }
    const body = e.response?.data
    const msg = body?.code ? `${body.code}: ${body.message}` : e.message
    return Promise.reject(new Error(msg))
  }
)

// 统一的错误提示：只读错误已在拦截器提示过，这里静默，避免落进通用「请求失败」二次报错
export function notifyError(e: any) {
  if (e?.isReadonly) return
  ElMessage.error(e?.message ?? String(e))
}

export default http
