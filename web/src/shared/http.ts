import axios from 'axios'

// Vite 代理 /erp 到本地后端 28080
export const http = axios.create({ baseURL: '/', timeout: 15000 })

http.interceptors.response.use(
  (r) => r.data,
  (e) => {
    const body = e.response?.data
    const msg = body?.code ? `${body.code}: ${body.message}` : e.message
    return Promise.reject(new Error(msg))
  }
)

export default http
