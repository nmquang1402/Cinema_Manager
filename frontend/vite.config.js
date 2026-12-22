import path from 'node:path'
import { pathToFileURL } from 'node:url'
import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

export default defineConfig(async ({ mode }) => {
  let demoPlugin = null
  if (mode === 'mock') {
    const mockDemoPath = pathToFileURL(path.resolve(process.cwd(), 'mock/demo.js')).href
    demoPlugin = (await import(/* @vite-ignore */ mockDemoPath)).demoPlugin
  }
  return {
    plugins: [react(), ...(demoPlugin ? [demoPlugin()] : [])],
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
  }
})
