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
    // P2.4: VITE_ENABLE_UNVERIFIED_PATHS must NOT be set here.
    // Unverified paths (gas.zip, STON.fi, TON devnet) are off by
    // default; the tests whose subject is one of those paths opt
    // in per test with vi.stubEnv, and unverified-paths.test.ts
    // proves the shipped default. Force-enabling it suite-wide
    // would hide a broken default-off gate.
    env: { VITE_PRICE_FEED_STREAM: 'off' },
  },
})
