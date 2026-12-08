import { resolve } from 'node:path';
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';

/**
 * Two separate single-page apps, built from two entry points:
 *   /citizen/  -> citizen/index.html (citizen space)
 *   /agent/    -> agent/index.html   (agent space)
 * In dev, deep links of each app fall back to its own index.html (nginx does the same in Docker).
 */
function spaceFallback(): Plugin {
  return {
    name: 'ecotrack-space-fallback',
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const path = (req.url ?? '/').split('?')[0];
        if (path === '/') {
          res.statusCode = 302;
          res.setHeader('Location', '/citizen/');
          res.end();
          return;
        }
        for (const space of ['citizen', 'agent']) {
          if ((path === `/${space}` || path.startsWith(`/${space}/`)) && !/\.[a-z0-9]+$/i.test(path)) {
            req.url = `/${space}/index.html`;
          }
        }
        next();
      });
    },
  };
}

// In dev, /api is forwarded to the API gateway, so the browser sees a single origin (no CORS problem).
export default defineConfig({
  appType: 'mpa',
  plugins: [react(), spaceFallback()],
  build: {
    rollupOptions: {
      input: {
        citizen: resolve(__dirname, 'citizen/index.html'),
        agent: resolve(__dirname, 'agent/index.html'),
      },
    },
  },
  server: {
    port: 5173,
    proxy: { '/api': { target: process.env.VITE_GATEWAY_URL ?? 'http://localhost:8080', changeOrigin: true } },
  },
});
