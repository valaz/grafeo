import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

// Vite 8 parses `.js` files without JSX enabled (oxc infers the language from
// the file extension); vitejs/vite#22037 confirmed no built-in support. The
// CRA-era codebase keeps JSX in `.js` files, so pre-transform them with
// `lang: 'jsx'` before the bundler's parser sees them (workaround from
// vitejs/vite#21505).
const jsxInJsPlugin = {
  name: 'grafeo-jsx-in-js',
  enforce: 'pre',
  async transform(code, id) {
    const file = id.split('?')[0];
    if (!file.endsWith('.js') || file.includes('node_modules')) return null;
    const { transformWithOxc } = await import('vite');
    return transformWithOxc(code, file, { lang: 'jsx' });
  },
};

export default defineConfig({
  plugins: [
    jsxInJsPlugin,
    react(),
    VitePWA({
      // The app keeps its own registration lifecycle in
      // src/registerServiceWorker.js (CRA workbox 4 era): the plugin only
      // generates the precaching service worker, it does not inject a
      // registration script into index.html.
      injectRegister: false,
      // CRA emitted build/service-worker.js; keep the same filename.
      filename: 'service-worker.js',
      // CRA behavior: a new worker installs in the background and activates
      // on the next visit ("N+1" update). No skipWaiting/clientsClaim.
      registerType: 'prompt',
    }),
  ],
  build: {
    // Dockerfile copies /app/build and nginx serves it; keep the location.
    outDir: 'build',
    // Oldest browsers from the package.json browserslist query
    // (">0.2%, not dead, not ie <= 11, not op_mini all"): chrome 49,
    // firefox 88, ios 12.2, safari 13.1, samsung 13 (chromium), opera 75,
    // and_uc 12.12 (chromium). esbuild has no target for the Android 4.4
    // stock browser or UC 12.12 directly; chrome49/ios12 are the oldest
    // expressible targets covering this set (see E4B log).
    target: ['chrome49', 'firefox88', 'ios12', 'safari13'],
  },
  server: {
    // Preserve the CRA `HTTPS=true react-scripts start` behavior.
    https: true,
  },
  test: {
    environment: 'jsdom',
    // src/App.test.js uses bare `it(...)` (jest globals).
    globals: true,
    // Load the runtime window.env configuration (public/config.js) into the
    // jsdom window before application modules are evaluated, mirroring the
    // browser load order (config.js runs before the app entry point).
    setupFiles: ['./vitest-setup.js'],
  },
});