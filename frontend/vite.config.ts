import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Backend = new BBPS service (slices 0-10). In dev the API is reached through
// an SSH tunnel: ssh -N -L 8090:127.0.0.1:8090 ec2-user@16.113.121.98
// so /api proxies to 127.0.0.1:8090. In production the site is same-origin.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8090',
        changeOrigin: true,
      },
    },
  },
})
