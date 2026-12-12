// @vitest-environment jsdom
import { act, cleanup, render, screen } from '@testing-library/react'
import { createMemoryRouter, Link, RouterProvider } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { leaveAnalytics } from './leaveAnalytics'

const assign = vi.fn()

function setUp({ beacon, loadedAt }: { beacon: boolean; loadedAt: string }) {
  if (beacon) {
    const script = document.createElement('script')
    script.setAttribute('data-cf-beacon', '{"token":"x","spa":true}')
    document.body.append(script)
  }
  vi.spyOn(performance, 'getEntriesByType').mockReturnValue([{ name: `https://hat-lanh.com${loadedAt}` } as PerformanceEntry])
  vi.stubGlobal('location', { ...window.location, assign })
}

afterEach(() => {
  cleanup()
  document.querySelectorAll('script[data-cf-beacon]').forEach((s) => s.remove())
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  assign.mockReset()
})

function renderApp(start: string) {
  const router = createMemoryRouter(
    [
      { path: '/thanh-toan', element: <Link to="/don-hang/HL261013ABCD?t=secret">Xem đơn</Link> },
      { path: '/don-hang/:code', loader: leaveAnalytics, element: <h1>Đơn hàng</h1> },
    ],
    { initialEntries: [start] },
  )
  render(<RouterProvider router={router} />)
  return router
}

describe('leaveAnalytics', () => {
  it('with the beacon running, loads the order page afresh before the address changes (the beacon never sees it)', async () => {
    setUp({ beacon: true, loadedAt: '/thanh-toan' })
    const router = renderApp('/thanh-toan')
    await act(async () => screen.getByRole('link', { name: 'Xem đơn' }).click())
    expect(assign).toHaveBeenCalledWith('/don-hang/HL261013ABCD?t=secret')
    // React Router never moved to the order page: no history entry for the beacon to report
    expect(router.state.location.pathname).toBe('/thanh-toan')
    expect(screen.queryByRole('heading', { name: 'Đơn hàng' })).toBeNull()
  })

  it('without the beacon (development, or a page served without it), an ordinary in-app navigation', async () => {
    setUp({ beacon: false, loadedAt: '/thanh-toan' })
    const router = renderApp('/thanh-toan')
    await act(async () => screen.getByRole('link', { name: 'Xem đơn' }).click())
    expect(await screen.findByRole('heading', { name: 'Đơn hàng' })).toBeTruthy()
    expect(router.state.location.pathname).toBe('/don-hang/HL261013ABCD')
    expect(assign).not.toHaveBeenCalled()
  })

  it('never reloads the address the page was loaded at (no loop if the server still sent the beacon)', async () => {
    setUp({ beacon: true, loadedAt: '/don-hang/HL261013ABCD' })
    renderApp('/don-hang/HL261013ABCD?t=secret')
    expect(await screen.findByRole('heading', { name: 'Đơn hàng' })).toBeTruthy()
    expect(assign).not.toHaveBeenCalled()
  })
})

