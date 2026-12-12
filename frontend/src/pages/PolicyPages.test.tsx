// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react'
import { createMemoryRouter, Navigate, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { formatPolicyVersion } from '../lib/siteInfo'
import { UPDATED } from '../lib/policyDates'
import { ContactPage, ReturnPolicyPage, ShippingPolicyPage, TermsPage } from './PolicyPages'

// The server's PolicyVersion.CURRENT, as /api/site hands it out
vi.mock('../lib/siteInfo', async (importActual) => ({
  ...(await importActual<typeof import('../lib/siteInfo')>()),
  useSiteInfo: () => ({ siteUrl: '', business: {}, policyVersion: '2026-11-03' }),
}))

beforeAll(() => {
  Element.prototype.scrollIntoView = () => {}
})
afterEach(cleanup)

function Where() {
  const { pathname, hash } = useLocation()
  return <output data-testid="where">{pathname + hash}</output>
}

/** The same policy routes as main.tsx, redirects included */
function renderAt(path: string) {
  const router = createMemoryRouter(
    [
      { path: '/chinh-sach-doi-tra', element: <ReturnPolicyPage /> },
      { path: '/chinh-sach-van-chuyen', element: <ShippingPolicyPage /> },
      { path: '/dieu-khoan-giao-dich', element: <><TermsPage /><Where /></> },
      { path: '/dieu-khoan-su-dung', element: <Navigate to="/dieu-khoan-giao-dich" replace /> },
      { path: '/chinh-sach-bao-mat', element: <Navigate to="/dieu-khoan-giao-dich#bao-mat" replace /> },
      { path: '/lien-he', element: <ContactPage /> },
    ],
    { initialEntries: [path] },
  )
  return render(<RouterProvider router={router} />)
}

const PAGES = ['/chinh-sach-doi-tra', '/chinh-sach-van-chuyen', '/dieu-khoan-giao-dich', '/lien-he']

describe('policy pages', () => {
  it.each(PAGES)('%s shows the final text, no draft marker or internal note', (path) => {
    const { container } = renderAt(path)
    const text = container.textContent ?? ''
    expect(text).toMatch(/Cập nhật lần cuối: \d{2}\/1[12]\/2026/)
    for (const hidden of ['Bản nháp', 'CẦN ĐIỀN', 'AGENT', 'Tên chủ sở hữu', '[link:']) expect(text).not.toContain(hidden)
  })

  it('dates each page by its own last change, not by the consent version', () => {
    // The consent version (mocked /api/site) stays 2026-11-03; shipping fee changes moved only the shipping page
    const dated = (path: string) => renderAt(path).container.textContent?.match(/Cập nhật lần cuối: (\d{2}\/\d{2}\/\d{4})/)?.[1]
    expect(dated('/chinh-sach-van-chuyen')).toBe('16/11/2026')
    cleanup()
    expect(dated('/chinh-sach-doi-tra')).toBe('03/11/2026')
    cleanup()
    expect(dated('/dieu-khoan-giao-dich')).toBe('12/12/2026')
    cleanup()
    expect(dated('/lien-he')).toBe('09/12/2026')
    expect(UPDATED.shipping).toBe('2026-11-16')
  })

  it('formats ISO dates only', () => {
    expect(formatPolicyVersion('2026-11-03')).toBe('03/11/2026')
    expect(formatPolicyVersion(undefined)).toBeNull()
    expect(formatPolicyVersion('03/11/2026')).toBeNull()
  })

  it('links the phone, the email, the fanpage and the Shopee shop', () => {
    renderAt('/lien-he')
    expect(screen.getByRole('link', { name: '0898 98 68 21' }).getAttribute('href')).toBe('tel:0898986821')
    expect(screen.getByRole('link', { name: 'hatlanhstore@gmail.com' }).getAttribute('href')).toBe('mailto:hatlanhstore@gmail.com')
    const fanpage = screen.getByRole('link', { name: /facebook\.com/ })
    expect(fanpage.getAttribute('target')).toBe('_blank')
    expect(fanpage.getAttribute('rel')).toBe('noopener noreferrer')
    const shopee = screen.getByRole('link', { name: /shopee\.vn\/hatlanhstore/ })
    expect(shopee.getAttribute('href')).toBe('https://shopee.vn/hatlanhstore')
    expect(shopee.getAttribute('target')).toBe('_blank')
    expect(shopee.getAttribute('rel')).toBe('noopener noreferrer')
    expect(shopee.closest('li')!.textContent).toMatch(/^Shopee:/)
    expect(screen.queryByText(/TikTok/)).toBeNull()
    expect(screen.getByRole('link', { name: 'Tra cứu đơn hàng' }).getAttribute('href')).toBe('/tra-cuu-don-hang')
  })

  it('turns [link: …] into links inside the site', () => {
    renderAt('/chinh-sach-van-chuyen')
    expect(screen.getByRole('link', { name: 'Chính sách đổi trả và Đồng kiểm' }).getAttribute('href')).toBe('/chinh-sach-doi-tra')
  })

  it('puts the privacy policy in part B (#bao-mat) of the terms page; Telegram (no customer data) is not a third party', () => {
    const { container } = renderAt('/dieu-khoan-giao-dich')
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Điều khoản giao dịch chung và Chính sách bảo mật')
    const privacy = container.querySelector('#bao-mat')!
    expect(privacy.textContent).toBe('Phần B. Chính sách bảo mật')
    expect(privacy.closest('section')!.textContent).not.toContain('Telegram')
  })

  it('names Cloudflare Web Analytics in part B: cookieless, among the third parties', () => {
    const { container } = renderAt('/dieu-khoan-giao-dich')
    const privacy = container.querySelector('#bao-mat')!.closest('section')!.textContent ?? ''
    expect(privacy).toContain(
      'Website dùng Cloudflare Web Analytics để thống kê lượt truy cập; công cụ này không dùng cookie và không thu thập thông tin nhận dạng cá nhân.',
    )
    expect(privacy).toContain('Thống kê truy cập: Cloudflare Web Analytics.')
  })

  it('lists every data right with its response time, and concrete retention periods', () => {
    const { container } = renderAt('/dieu-khoan-giao-dich')
    const privacy = container.querySelector('#bao-mat')!.closest('section')!.textContent ?? ''
    for (const right of ['hạn chế xử lý', 'Phản đối', 'Khiếu nại', 'Rút lại sự đồng ý', 'Yêu cầu xoá dữ liệu'])
      expect(privacy).toContain(right)
    for (const time of ['02 ngày làm việc', 'chỉnh sửa dữ liệu: trong 10 ngày', 'phản đối xử lý: trong 15 ngày', 'Xoá dữ liệu: trong 20 ngày'])
      expect(privacy).toContain(time)
    expect(privacy).not.toContain('thời gian cần thiết')
    expect(privacy).not.toContain('TODO')
  })

  it('does not treat visiting the site as agreeing, and applies changes only to later orders', () => {
    const { container } = renderAt('/dieu-khoan-giao-dich')
    const text = container.textContent ?? ''
    expect(text).not.toMatch(/truy cập[^.]*đồng nghĩa/)
    expect(text).toContain('chỉ áp dụng cho các đơn hàng đặt từ ngày có hiệu lực đó trở đi')
  })

  it('states one shipping rule, the one the checkout applies: 30.000đ below 199.000đ, free from it', () => {
    const { container } = renderAt('/chinh-sach-van-chuyen')
    const text = container.textContent ?? ''
    expect(text).not.toContain('Hoặc:')
    expect(text).toContain('Giao Tiêu chuẩn toàn quốc: 30.000đ cho đơn hàng có tổng giá trị dưới 199.000đ; miễn phí cho đơn từ')
    expect(text).toMatch(/miễn phí giao hàng tiêu chuẩn toàn quốc cho đơn hàng có tổng giá trị từ 199\.000đ trở lên/)
    expect(text).toContain('Phí vận chuyển tính theo cước phí thực tế của ứng dụng giao hàng')
    // Neither the old threshold, nor free shipping on every order, nor a capped express support
    expect(text).not.toMatch(/500\.000|cho mọi đơn hàng|Hỗ trợ tối đa/)
  })

  it('keeps the 72-hour limit for transport damage, wrong or missing items, and quality defects until the expiry date', () => {
    const { container } = renderAt('/chinh-sach-doi-tra')
    const text = container.textContent ?? ''
    expect(text).toMatch(/Hư hỏng do vận chuyển, giao sai[^:]*thiếu số lượng[^:]*: trong vòng 03 ngày \(72 giờ\)/)
    expect(text).toMatch(/Lỗi chất lượng[^:]*mốc, hôi dầu[^:]*: Hạt Lành tiếp nhận cho đến hết hạn sử dụng/)
    // Unchanged until the owner hears from a lawyer
    expect(text).toContain('Khách hàng thay đổi ý định mua hàng (không muốn mua nữa).')
  })

  it('sends the old addresses to the merged page', async () => {
    renderAt('/dieu-khoan-su-dung')
    expect((await screen.findByTestId('where')).textContent).toBe('/dieu-khoan-giao-dich')
    cleanup()
    renderAt('/chinh-sach-bao-mat')
    expect((await screen.findByTestId('where')).textContent).toBe('/dieu-khoan-giao-dich#bao-mat')
  })
})
