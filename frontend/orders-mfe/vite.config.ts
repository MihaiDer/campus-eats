import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';

export default defineConfig({
  // absolute base, so the shell (another origin) fetches this remote's chunks from port 3001
  base: 'http://localhost:3001/',
  plugins: [
    react(),
    federation({
      name: 'orders',
      dts: false,
      filename: 'remoteEntry.js',
      exposes: {
        './MenuPage': './src/MenuPage.tsx',
        './MyOrdersPage': './src/MyOrdersPage.tsx',
      },
      shared: { react: { singleton: true }, 'react-dom': { singleton: true } },
    }),
  ],
  server: { port: 3001, origin: 'http://localhost:3001' },
  build: { target: 'esnext' },
});
