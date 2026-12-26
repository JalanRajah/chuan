import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig(({ mode }) => ({
  base: './',
  plugins: [
    react(),
    tailwindcss(),
    (mode === 'reader' || mode === 'android') && {
      name: 'chuan-reader-entry',
      transformIndexHtml: {
        order: 'pre',
        handler: (html) => html.replace('/src/browser/main.tsx', '/src/main.tsx'),
      },
    },
  ],
  build: {
    // Only the portable web preview inlines the demo images. Android debug uses assets.
    chunkSizeWarningLimit: mode === 'android' ? 650 : 1300,
    rolldownOptions: { output: { codeSplitting: mode === 'android' ? undefined : false } },
    license: { fileName: 'dependencies.md' },
  },
}))
