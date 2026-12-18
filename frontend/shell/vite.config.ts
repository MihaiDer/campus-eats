import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { federation } from '@module-federation/vite';

// The browser loads the remotes straight from their own containers (host ports 3001 and 3002)
export default defineConfig({
  plugins: [
    react(),
    federation({
      name: 'shell',
      dts: false,
      remotes: {
        orders: { type: 'module', name: 'orders', entry: 'http://localhost:3001/remoteEntry.js' },
        stats: { type: 'module', name: 'stats', entry: 'http://localhost:3002/remoteEntry.js' },
      },
      shared: { react: { singleton: true }, 'react-dom': { singleton: true } },
    }),
  ],
  server: { port: 3000 },
  build: { target: 'esnext' },
});
