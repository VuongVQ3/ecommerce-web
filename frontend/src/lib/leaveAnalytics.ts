import type { LoaderFunctionArgs } from 'react-router'

/** The path this document was loaded at (React Router changes the URL without a load) */
export function loadedAtPath(): string {
  const entry = performance.getEntriesByType?.('navigation')[0] as PerformanceNavigationTiming | undefined
  try {
    return new URL(entry?.name ?? window.location.href).pathname
  } catch {
    return window.location.pathname
  }
}

/** The Cloudflare Web Analytics beacon of a shop page is running in this document */
export function hasBeacon(): boolean {
  return document.querySelector('script[data-cf-beacon]') !== null
}

/**
 * Route loader for pages Cloudflare Web Analytics must never see: order pages (their address holds the order code)
 * and the back office. With "spa": true the beacon reports every in-app page change, so when this document has the
 * beacon (it was loaded on a shop page), the page is loaded afresh instead: loaders run before React Router changes
 * the URL, so the beacon never sees the address, and the server sends these pages without it (HtmlPages.renderPrivate).
 * The navigation never finishes (the browser is leaving). No beacon (development, or already loaded without it): an
 * ordinary in-app navigation. Never for the address this document was loaded at, so a server that still sent the
 * beacon could not cause a reload loop.
 */
export function leaveAnalytics({ request }: LoaderFunctionArgs): Promise<null> | null {
  const url = new URL(request.url)
  if (!hasBeacon() || url.pathname === loadedAtPath()) return null
  window.location.assign(url.pathname + url.search + url.hash)
  return new Promise<null>(() => {})
}
