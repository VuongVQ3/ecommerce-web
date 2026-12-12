import { describe, expect, it } from 'vitest'
import { analyticsSnippet, DEFAULT_CF_ANALYTICS_TOKEN, isNoAnalyticsPath } from './cfAnalytics'

describe('analyticsSnippet', () => {
  it('writes the deferred beacon with the token and SPA mode, between the markers the server removes', () => {
    expect(analyticsSnippet(DEFAULT_CF_ANALYTICS_TOKEN)).toBe(
      '<!--cf-analytics--><script defer src="https://static.cloudflareinsights.com/beacon.min.js" ' +
        `data-cf-beacon='{"token":"46518d9300ae46b0ba90b51f9f101b7e","spa":true}'></script><!--/cf-analytics-->`,
    )
  })

  it('writes nothing for an empty token, and refuses anything that is not a token', () => {
    expect(analyticsSnippet('')).toBe('')
    expect(analyticsSnippet('  ')).toBe('')
    expect(() => analyticsSnippet(`abc'><script>alert(1)</script>`)).toThrow(/not a Cloudflare Web Analytics token/)
  })
})

describe('isNoAnalyticsPath', () => {
  it('covers the back office and the CMS only', () => {
    for (const path of ['/admin', '/admin/don-hang', '/author', '/author/sites/1']) expect(isNoAnalyticsPath(path)).toBe(true)
    for (const path of ['/', '/san-pham', '/administrator', '/authors', '/tai-khoan']) expect(isNoAnalyticsPath(path)).toBe(false)
  })
})
