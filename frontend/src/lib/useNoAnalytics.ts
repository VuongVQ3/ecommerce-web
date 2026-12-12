import { useEffect } from 'react'
import { isNoAnalyticsPath } from './cfAnalytics'
import { hasBeacon, loadedAtPath } from './leaveAnalytics'

/**
 * The back office and the CMS are left out of Cloudflare Web Analytics. Entering them from a shop page goes through
 * leaveAnalytics (route loader, a fresh page load without the beacon); this is the safety net should the beacon still
 * be here (an entry the loader did not cover): the page is loaded again, without it. Only when the document was loaded
 * on a shop page, so a server that still sends the beacon cannot cause a reload loop.
 */
export function useNoAnalytics() {
  useEffect(() => {
    if (!hasBeacon()) return
    if (isNoAnalyticsPath(loadedAtPath())) return
    window.location.reload()
  }, [])
}
