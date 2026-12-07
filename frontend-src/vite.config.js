import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  // 相对基址：dist 可放到任意子目录/静态服务器下访问（ESM 仍需通过 http(s) 打开，不能直接双击 file://）
  base: './',
})
