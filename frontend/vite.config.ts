import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// В разработке фронт ходит в gateway через прокси — CORS не нужен, адреса те же, что в проде.
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: process.env.GATEWAY_URL ?? 'http://localhost:8080', changeOrigin: false },
    },
  },
})
