import { fileURLToPath } from 'node:url';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

const server = 'http://localhost:8080';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': fileURLToPath(new URL('src', import.meta.url)) } },
  build: {
    // The backend serves the page, so that it is one program with one address.
    outDir: '../backend/src/main/resources/static',
    emptyOutDir: true,
    assetsInlineLimit: 0, // the content policy of the backend allows no data: addresses
  },
  server: { proxy: { '/api': server, '/ws': { target: server, ws: true } } },
});
