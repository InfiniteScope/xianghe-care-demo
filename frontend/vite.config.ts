import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const port = Number(process.env.APP_PORT || 8080)
export default defineConfig({
  plugins: [vue()],
  server: {host:'127.0.0.1', proxy:{'/api':`http://127.0.0.1:${port}`}}
})
