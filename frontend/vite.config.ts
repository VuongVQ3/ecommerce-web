import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv, searchForWorkspaceRoot, type Plugin } from 'vite'
import { analyticsSnippet, DEFAULT_CF_ANALYTICS_TOKEN } from './src/lib/cfAnalytics.ts'

/**
 * Cloudflare Web Analytics (cookieless page views): the beacon goes into the built index.html only, so `npm run dev`
 * never counts our own visits. Token: VITE_CF_ANALYTICS_TOKEN (build time); unset = the shop's token, empty = no beacon.
 * The server leaves it out of the back office and the account pages (HtmlPages, between the cf-analytics markers).
 */
function cloudflareAnalytics(token: string): Plugin {
  return {
    name: 'cloudflare-web-analytics',
    apply: 'build',
    transformIndexHtml(html) {
      const snippet = analyticsSnippet(token)
      if (!snippet) return html
      if (!html.includes('</body>')) throw new Error('index.html has no </body> for the analytics beacon')
      return html.replace('</body>', `  ${snippet}\n  </body>`)
    },
  }
}

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const token = env.VITE_CF_ANALYTICS_TOKEN ?? DEFAULT_CF_ANALYTICS_TOKEN
  return {
    plugins: [react(), tailwindcss(), cloudflareAnalytics(token)],
    server: {
      // The CMS component registry lives in ../shared (shared with the backend)
      fs: { allow: [searchForWorkspaceRoot(process.cwd()), '../shared'] },
      // Forward API calls to the Spring Boot backend during development
      proxy: {
        '/api': 'http://localhost:8080',
      },
    },
  }
})
