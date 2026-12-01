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
  },
});
