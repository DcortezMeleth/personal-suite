import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import path from "path";

// Ports default to the app's slot (docs/CONVENTIONS.md). The issue worker's
// checkout runs the same app 100 higher, beside the owner's, by setting
// DELFIN_DEV_PORT and DELFIN_SERVER_PORT — the variable the backend reads.
const devPort = Number(process.env.DELFIN_DEV_PORT ?? 3000);
const backend = `http://localhost:${process.env.DELFIN_SERVER_PORT ?? 8080}`;

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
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
    },
  },
  build: {
    outDir: "dist",
  },
});
