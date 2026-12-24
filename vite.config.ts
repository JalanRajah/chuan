import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig(({ mode }) => ({
  base: './',
  plugins: [react(), tailwindcss()],
  build: {
    // Only the portable web preview inlines the demo images. Android debug uses assets.
    chunkSizeWarningLimit: mode === 'android' ? 500 : 1300,
    rolldownOptions: { output: { codeSplitting: false } },
    license: { fileName: 'dependencies.md' },
  },
}))
