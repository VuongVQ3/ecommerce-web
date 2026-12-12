// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../components/Toast'
import { api, ApiError, type TrackedOrder, type User } from '../lib/api'
import { readRecentOrders, saveRecentOrder } from '../lib/recentOrders'
import TrackOrderPage from './TrackOrderPage'

const signedIn = vi.hoisted(() => vi.fn())
const auth = vi.hoisted(() => ({ current: { user: null as User | null, loading: false } }))
vi.mock('../auth/AuthContext', () => ({ useAuth: () => ({ ...auth.current, signedIn }) }))

const TOKEN = 'AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde'
const CODE = 'HL261014ABCD'

const tracked: TrackedOrder = {
  code: CODE,
  status: 'CONFIRMED',
  statusLabel: 'Đã xác nhận',
  createdAt: '2026-10-14T03:00:00Z',
  customerName: 'Nguyễn Khách',
  maskedPhone: '09******78',
  maskedEmail: 'kh***@example.com',
  hasEmail: true,
  province: 'Thành phố Hà Nội',
  ward: 'Phường Ba Đình',
  addressLine: '12 Phố Test',
  paymentMethod: 'COD',
  items: [{ productId: 7, productName: 'Hạt chia Úc', unitPrice: 129_000, regularUnitPrice: 129_000, weightGrams: 500, quantity: 2, lineTotal: 258_000 }],
  subtotal: 258_000,
  shippingFee: 30_000,
  total: 288_000,
  carrier: null,
  trackingNumber: null,
  history: [
    { status: 'PENDING', label: 'Chờ xác nhận', at: '2026-10-14T03:00:00Z', reason: 'Đặt hàng' },
    { status: 'CONFIRMED', label: 'Đã xác nhận', at: '2026-10-14T04:00:00Z', reason: null },
  ],
  canCancel: false,
  canClaim: true,
  cancelReasonCode: null,
  cancelReasonLabel: null,
  cancelReason: null,
  cancelledByType: null,
}

function Where() {
  const location = useLocation()
  return <pre data-testid="where">{location.pathname + location.search}</pre>
}

function renderPage(state?: unknown) {
  const router = createMemoryRouter(
    [
      { path: '/don-hang/:code', element: <TrackOrderPage /> },
      { path: '*', element: <Where /> },
    ],
    { initialEntries: [{ pathname: `/don-hang/${CODE}`, search: `?t=${TOKEN}`, state }] },
  )
  return render(
    <ToastProvider>
      <RouterProvider router={router} />
    </ToastProvider>,
  )
}

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = function (this: HTMLDialogElement) {
    this.setAttribute('open', '')
  }
  HTMLDialogElement.prototype.close = function (this: HTMLDialogElement) {
    this.removeAttribute('open')
  }
})

beforeEach(() => {
  auth.current = { user: null, loading: false }
  signedIn.mockReset()
})

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  localStorage.clear()
  sessionStorage.clear()
})

describe('TrackOrderPage', () => {
  it('shows the whole order from the API after a reload (no navigation state)', async () => {
    const track = vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: CODE })).toBeTruthy()
    expect(track).toHaveBeenCalledWith(CODE, TOKEN, expect.anything())
    expect(screen.queryByText('Đặt hàng thành công!')).toBeNull()
    expect(screen.getByText('Hạt chia Úc')).toBeTruthy()
    expect(screen.getByText('12 Phố Test, Phường Ba Đình, Thành phố Hà Nội')).toBeTruthy()
    expect(screen.getByText(/09\*\*\*\*\*\*78/)).toBeTruthy()
    // An order placed before free shipping keeps the fee it paid
    expect(screen.getByText('Phí giao hàng').parentElement!.textContent).toBe('Phí giao hàng30.000₫')
    expect(screen.getByRole('list', { name: 'Tiến trình đơn hàng' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Sao chép link theo dõi' })).toBeTruthy()
    // Not cancellable once confirmed
    expect(screen.queryByRole('button', { name: 'Huỷ đơn hàng' })).toBeNull()
    // Remembered in this browser: code + token only
    expect(readRecentOrders()).toMatchObject([{ code: CODE, token: TOKEN }])
  })

  it('shows "Miễn phí" for an order without shipping fee', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue({ ...tracked, shippingFee: 0, total: 258_000 })
    renderPage()
    await screen.findByRole('heading', { level: 1, name: CODE })
    expect(screen.getByText('Phí giao hàng').parentElement!.textContent).toBe('Phí giao hàngMiễn phí')
  })

  it('shows the success banner only right after checkout', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    renderPage({ justPlaced: true })
    expect(await screen.findByText('Đặt hàng thành công!')).toBeTruthy()
  })

  it('shows the banner once when the page opened by a fresh load after checkout (no navigation state)', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    sessionStorage.setItem('hatlanh_just_placed', `/don-hang/${CODE}`)
    renderPage()
    expect(await screen.findByText('Đặt hàng thành công!')).toBeTruthy()
    await waitFor(() => expect(sessionStorage.getItem('hatlanh_just_placed')).toBeNull())
    cleanup()

    // Reload: no banner
    renderPage()
    await screen.findByRole('heading', { level: 1, name: CODE })
    expect(screen.queryByText('Đặt hàng thành công!')).toBeNull()
  })

  it('no banner for another order than the one just placed', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    sessionStorage.setItem('hatlanh_just_placed', '/don-hang/HL000000XXXX')
    renderPage()
    await screen.findByRole('heading', { level: 1, name: CODE })
    expect(screen.queryByText('Đặt hàng thành công!')).toBeNull()
  })

  it('explains how to look the order up when the link does not work', async () => {
    saveRecentOrder(CODE, TOKEN)
    vi.spyOn(api, 'trackOrder').mockRejectedValue(new ApiError('Không tìm thấy', 404, {}, 'ORDER_NOT_FOUND'))
    renderPage()
    expect(await screen.findByRole('heading', { name: 'Không mở được link theo dõi' })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Tra cứu đơn hàng' }).getAttribute('href')).toBe(`/tra-cuu-don-hang?code=${CODE}`)
    await waitFor(() => expect(readRecentOrders()).toEqual([]))
  })

  it('cancels with a chosen reason', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue({ ...tracked, status: 'PENDING', statusLabel: 'Chờ xác nhận', canCancel: true })
    const cancel = vi
      .spyOn(api, 'cancelTrackedOrder')
      .mockResolvedValue({ ...tracked, status: 'CANCELLED', statusLabel: 'Đã huỷ', canCancel: false })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: 'Huỷ đơn hàng' }))
    expect(screen.getByRole('heading', { name: `Huỷ đơn ${CODE}?` })).toBeTruthy()
    const confirm = screen.getByRole('button', { name: 'Huỷ đơn' }) as HTMLButtonElement
    expect(confirm.disabled).toBe(true)

    fireEvent.click(screen.getByLabelText('Đặt trùng đơn'))
    expect(confirm.disabled).toBe(false)
    fireEvent.click(confirm)
    await waitFor(() => expect(cancel).toHaveBeenCalledWith(CODE, TOKEN, { reasonCode: 'DUPLICATE_ORDER', reason: undefined }))
  })

  it('creates an account from the order and goes to the saved order', async () => {
    saveRecentOrder(CODE, TOKEN)
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    const user: User = { id: 'u1', email: 'khach@example.com', fullName: 'Nguyễn Khách', phone: '0912345678', role: 'CUSTOMER', emailVerified: false, passwordChangeRequired: false, hasPassword: true, privacyConsentRequired: false }
    const claim = vi.spyOn(api, 'claimAccount').mockResolvedValue(user)
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Lưu đơn hàng vào tài khoản' })).toBeTruthy()
    expect(screen.getByText('kh***@example.com')).toBeTruthy()
    fireEvent.change(screen.getByLabelText('Mật khẩu'), { target: { value: 'matkhau123' } })
    fireEvent.change(screen.getByLabelText('Nhập lại mật khẩu'), { target: { value: 'matkhau123' } })
    const privacy = screen.getByRole('checkbox', { name: /Tôi đồng ý với Chính sách bảo mật/ }) as HTMLInputElement
    expect(privacy.checked).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))
    expect(await screen.findByText('Bạn cần đồng ý với Chính sách bảo mật')).toBeTruthy()
    expect(claim).not.toHaveBeenCalled()
    fireEvent.click(privacy)
    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))

    expect(await screen.findByTestId('where')).toBeTruthy()
    expect(screen.getByTestId('where').textContent).toBe(`/tai-khoan/don-hang/${CODE}`)
    expect(claim).toHaveBeenCalledWith(CODE, TOKEN, {
      password: 'matkhau123',
      acceptTerms: true,
      acceptPrivacy: true,
      email: undefined,
    })
    expect(signedIn).toHaveBeenCalledWith(user)
    expect(readRecentOrders()).toEqual([])
  })

  it('offers sign-in when the email or phone already has an account', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    vi.spyOn(api, 'claimAccount').mockRejectedValue(new ApiError('exists', 409, {}, 'ACCOUNT_EXISTS'))
    renderPage()
    await screen.findByRole('heading', { name: 'Lưu đơn hàng vào tài khoản' })
    fireEvent.change(screen.getByLabelText('Mật khẩu'), { target: { value: 'matkhau123' } })
    fireEvent.change(screen.getByLabelText('Nhập lại mật khẩu'), { target: { value: 'matkhau123' } })
    fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đồng ý với Chính sách bảo mật/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Tạo tài khoản' }))

    expect(await screen.findByText('Email hoặc số điện thoại này đã có tài khoản.')).toBeTruthy()
    const login = screen.getByRole('link', { name: 'Đăng nhập để lưu đơn' })
    expect(login.getAttribute('href')).toBe(`/dang-nhap?next=${encodeURIComponent(`/don-hang/${CODE}?t=${TOKEN}`)}`)
  })

  it('asks for an email when the order has none, and can be dismissed', async () => {
    vi.spyOn(api, 'trackOrder').mockResolvedValue({ ...tracked, hasEmail: false, maskedEmail: null })
    renderPage()
    await screen.findByRole('heading', { name: 'Lưu đơn hàng vào tài khoản' })
    expect(screen.getByLabelText('Email')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Đóng lời mời tạo tài khoản' }))
    expect(screen.queryByRole('heading', { name: 'Lưu đơn hàng vào tài khoản' })).toBeNull()
    expect(sessionStorage.getItem(`hatlanh_claim_dismissed_${CODE}`)).toBe('1')
  })

  it('a signed-in visitor (staff helping the buyer) neither remembers nor saves the order', async () => {
    auth.current = { user: { id: 'a1', email: 'admin@example.com', fullName: 'Quản Trị', phone: null, role: 'ADMIN', emailVerified: true, passwordChangeRequired: false, hasPassword: true, privacyConsentRequired: false }, loading: false }
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    const claim = vi.spyOn(api, 'claimOrders')
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: CODE })).toBeTruthy()
    expect(readRecentOrders()).toEqual([])
    expect(claim).not.toHaveBeenCalled()
    expect(screen.queryByRole('button', { name: 'Lưu vào tài khoản' })).toBeNull()
  })

  it('a signed-in customer saves the order only after confirming', async () => {
    auth.current = { user: { id: 'u1', email: 'an@example.com', fullName: 'Trần An', phone: '0912345678', role: 'CUSTOMER', emailVerified: true, passwordChangeRequired: false, hasPassword: true, privacyConsentRequired: false }, loading: false }
    vi.spyOn(api, 'trackOrder').mockResolvedValue(tracked)
    const claim = vi.spyOn(api, 'claimOrders').mockResolvedValue({ claimed: [CODE], skipped: [] })
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Lưu vào tài khoản' }))
    expect(claim).not.toHaveBeenCalled()
    expect(screen.getByText(`Gắn đơn ${CODE} vào tài khoản an@example.com?`)).toBeTruthy()
    expect(readRecentOrders()).toEqual([])
    fireEvent.click(screen.getByRole('button', { name: 'Gắn đơn' }))
    await waitFor(() => expect(claim).toHaveBeenCalledWith([{ code: CODE, token: TOKEN }]))
    expect(await screen.findByTestId('where')).toHaveProperty('textContent', `/tai-khoan/don-hang/${CODE}`)
  })
})
