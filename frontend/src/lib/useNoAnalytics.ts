import { useEffect } from 'react'
import { isNoAnalyticsPath } from './cfAnalytics'

/** The URL this document was loaded at (not the current one: React Router changes that without a load) */
function loadedAt(): string {
  const entry = performance.getEntriesByType?.('navigation')[0] as PerformanceNavigationTiming | undefined
  try {
    return new URL(entry?.name ?? window.location.href).pathname
  } catch {
    return window.location.pathname
  }
}

/**
 * The back office and the CMS are left out of Cloudflare Web Analytics: the server sends their pages without the
 * beacon, but a staff member who comes from the shop (sign-in redirect, a link) still has the beacon of the shop page,
 * and with "spa": true it would count every back-office page. Then the page is loaded again, without it. Only when the
 * document was loaded on a shop page, so a server that still sends the beacon cannot cause a reload loop.
 */
export function useNoAnalytics() {
  useEffect(() => {
    if (!document.querySelector('script[data-cf-beacon]')) return
    if (isNoAnalyticsPath(loadedAt())) return
    window.location.reload()
  }, [])
}
