import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    // In dev, forward API calls to the Javalin server on :7070.
    proxy: { '/api': 'http://localhost:7070' },
  },
})
