import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

export default defineConfig(async ({ mode }) => ({
  plugins: [
    react(),
    ...(mode === 'mock' ? [(await import('./mock/demo.js')).demoPlugin()] : []),
  ],
  test: {
    environment: 'jsdom',
  },
  server: {
    proxy: {
      '/api': {
        target: process.env.BACKEND_URL || 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
}))
