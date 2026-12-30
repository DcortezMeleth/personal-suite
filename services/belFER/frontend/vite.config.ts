import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import path from "path";

// Ports default to the app's slot (docs/CONVENTIONS.md). The issue worker's
// checkout runs the same app 100 higher, beside the owner's, by setting
// BELFER_DEV_PORT and BELFER_SERVER_PORT — the variable the backend reads.
const devPort = Number(process.env.BELFER_DEV_PORT ?? 3001);
const backend = `http://localhost:${process.env.BELFER_SERVER_PORT ?? 8081}`;

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      // The shared design system is resolved from source, so there is no build
      // step between editing a component and seeing it here.
      "@delfin/ui": path.resolve(import.meta.dirname, "../../../libs/ui/src/index.ts"),
    },
  },
  server: {
    port: devPort,
    proxy: {
      "/api": {
        target: backend,
        changeOrigin: true,
      },
      // /health sits at the root rather than under /api, so that a readiness
      // probe does not depend on the API routes being wired up. That means it
      // needs proxying explicitly — and the same applies to the nginx config
      // when belFER is eventually containerised.
      "/health": {
        target: backend,
        changeOrigin: true,
      },
    },
  },
  build: {
    outDir: "dist",
  },
});
