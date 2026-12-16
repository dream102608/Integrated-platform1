import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  return {
    plugins: [vue()],
    // 生产构建会清空 build。开发依赖缓存必须独立，否则在 dev 运行时构建会导致 504 白屏。
    cacheDir: `.vite-cache/${mode}`,
    build: { outDir: 'build' },
    server: {
      proxy: {
        '/api': { target: env.VITE_API_TARGET || 'http://localhost:8080' },
      },
    },
  }
})
