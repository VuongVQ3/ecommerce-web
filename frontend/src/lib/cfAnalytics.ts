/**
 * Cloudflare Web Analytics: cookieless page views. The beacon is written into the built index.html by vite.config.ts
 * (never in `npm run dev`); the server removes it, markers included, from the back office and the account pages
 * (HtmlPages). "spa": true makes the beacon count React Router page changes itself.
 */

/** The shop's site token (public: it is in every page). */
export const DEFAULT_CF_ANALYTICS_TOKEN = '46518d9300ae46b0ba90b51f9f101b7e'

export const BEACON_SRC = 'https://static.cloudflareinsights.com/beacon.min.js'

/** Around the beacon in index.html, so the server can leave it out (HtmlPages.ANALYTICS_START / END). */
export const MARKER_START = '<!--cf-analytics-->'
export const MARKER_END = '<!--/cf-analytics-->'

/**
 * Paths whose pages never carry the beacon; entering them from a page that has it loads them afresh (lib/leaveAnalytics).
 * The order pages (/don-hang/…, /tai-khoan/don-hang/…, /dat-hang-thanh-cong/…) are left out the same way: their address
 * holds the order code.
 */
export const NO_ANALYTICS_PREFIXES = ['/admin', '/author'] as const

/** The script element with its markers; '' (no beacon) for an empty token. Throws on anything but a Cloudflare token. */
export function analyticsSnippet(token: string): string {
  const value = token.trim()
  if (!value) return ''
  if (!/^[0-9a-f]{32}$/.test(value)) throw new Error(`VITE_CF_ANALYTICS_TOKEN is not a Cloudflare Web Analytics token: "${value}"`)
  return `${MARKER_START}<script defer src="${BEACON_SRC}" data-cf-beacon='{"token":"${value}","spa":true}'></script>${MARKER_END}`
}

/** True for /admin, /admin/…, /author, /author/… (not /administrator) */
export function isNoAnalyticsPath(pathname: string): boolean {
  return NO_ANALYTICS_PREFIXES.some((p) => pathname === p || pathname.startsWith(`${p}/`))
}
