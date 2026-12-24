import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig(({ mode }) => ({
  base: './',
  plugins: [react(), tailwindcss()],
  build: {
    // Only the portable web preview inlines the demo images. Android debug uses assets.
    chunkSizeWarningLimit: mode === 'android' ? 650 : 1300,
    rolldownOptions: { output: { codeSplitting: mode === 'android' ? undefined : false } },
    license: { fileName: 'dependencies.md' },
  },
}))
