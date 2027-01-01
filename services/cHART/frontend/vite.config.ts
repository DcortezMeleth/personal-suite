import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import path from "path";

// Ports default to the app's slot (docs/CONVENTIONS.md). The issue worker's
// checkout runs the same app 100 higher, beside the owner's, by setting
// CHART_DEV_PORT and CHART_SERVER_PORT — the variable the backend reads.
const devPort = Number(process.env.CHART_DEV_PORT ?? 3002);
const backend = `http://localhost:${process.env.CHART_SERVER_PORT ?? 8082}`;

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
      // Outside /api, so it needs a line of its own, as in infra/nginx.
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
