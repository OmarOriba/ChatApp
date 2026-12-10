import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    host: '0.0.0.0',
    proxy: {
      '/chat': { target: 'ws://localhost:8080', ws: true },
      '/api': 'http://localhost:8080',
      '/stats': 'http://localhost:8080',
      '/app.js': 'http://localhost:8080',
      '/styles.css': 'http://localhost:8080',
      '/assets': 'http://localhost:8080',
    },
  },
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: false,
  },
});
