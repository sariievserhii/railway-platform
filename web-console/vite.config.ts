import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

// The console is served by the nginx edge at https://localhost/ (same origin as /api and /auth: no CORS).
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: 'dist',
    sourcemap: false,
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test/setup.ts'],
    // `npm run coverage`: coverage/lcov.info for SonarQube (scripts/sonar-scan.sh)
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'lcov'],
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.test.{ts,tsx}', 'src/test/**', 'src/vite-env.d.ts', 'src/main.tsx'],
    },
  },
});
