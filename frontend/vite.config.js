import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // In development the UI runs on :5173 and Spring Boot on :8080.
    // The proxy forwards /api calls to Spring Boot, so no CORS setup is needed.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  build: {
    // Maven copies this folder into the jar (see pom.xml)
    outDir: 'dist',
  },
});
