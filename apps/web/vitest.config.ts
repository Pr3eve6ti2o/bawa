import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  test: {
    include: ['src/**/*.test.{ts,tsx}'],
    environment: 'node',
    setupFiles: ['src/test-setup.ts'],
    // The CEX price stream is default-on in the app; the suite runs
    // with it explicitly off so REST price tests stay deterministic
    // and no test opens a real venue socket. Stream tests stub
    // VITE_PRICE_FEED_STREAM=cex themselves.
    env: { VITE_PRICE_FEED_STREAM: 'off' },
  },
})
