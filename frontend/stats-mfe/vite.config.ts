import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';

export default defineConfig({
  // absolute base, so the shell (another origin) fetches this remote's chunks from port 3002
  base: 'http://localhost:3002/',
  plugins: [
    react(),
    federation({
      name: 'stats',
      dts: false,
      filename: 'remoteEntry.js',
      exposes: {
        './Hello': './src/Hello.tsx',
        './StatsPage': './src/StatsPage.tsx',
      },
      shared: { react: { singleton: true }, 'react-dom': { singleton: true } },
    }),
  ],
  server: { port: 3002, origin: 'http://localhost:3002' },
  build: { target: 'esnext' },
});
