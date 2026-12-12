// @vitest-environment jsdom
import { cleanup, renderHook } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useNoAnalytics } from './useNoAnalytics'

const reload = vi.fn()

function setUp({ beacon, loadedAt }: { beacon: boolean; loadedAt: string }) {
  if (beacon) {
    const script = document.createElement('script')
    script.setAttribute('data-cf-beacon', '{"token":"x","spa":true}')
    document.body.append(script)
  }
  vi.spyOn(performance, 'getEntriesByType').mockReturnValue([{ name: `https://hat-lanh.com${loadedAt}` } as PerformanceEntry])
  vi.stubGlobal('location', { ...window.location, href: `https://hat-lanh.com/admin`, pathname: '/admin', reload })
}

afterEach(() => {
  cleanup()
  document.querySelectorAll('script[data-cf-beacon]').forEach((s) => s.remove())
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  reload.mockReset()
})

describe('useNoAnalytics', () => {
  it('reloads once when the back office opens in a page loaded on the shop (beacon present)', () => {
    setUp({ beacon: true, loadedAt: '/san-pham' })
    renderHook(() => useNoAnalytics())
    expect(reload).toHaveBeenCalledTimes(1)
  })

  it('does nothing without the beacon (served by the server for /admin, or in development)', () => {
    setUp({ beacon: false, loadedAt: '/san-pham' })
    renderHook(() => useNoAnalytics())
    expect(reload).not.toHaveBeenCalled()
  })

  it('never loops: no reload when the page was loaded on /admin, even if the beacon is there', () => {
    setUp({ beacon: true, loadedAt: '/admin/don-hang' })
    renderHook(() => useNoAnalytics())
    expect(reload).not.toHaveBeenCalled()
  })
})
