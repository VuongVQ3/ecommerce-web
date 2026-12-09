// @vitest-environment jsdom
import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, type Page, type ProductDetail, type ProductSummary } from '../lib/api'
import { resetInitialData } from '../lib/initialData'
import ProductDetailPage from './ProductDetailPage'

vi.mock('../cart/CartContext', () => ({
  useCart: () => ({ view: null, addItem: vi.fn(), openDrawer: vi.fn(), count: 0, getQuantity: () => 0, setQuantity: vi.fn() }),
}))
vi.mock('../components/Toast', () => ({ useToast: () => vi.fn() }))

const CATEGORY = { id: 1, name: 'Hạt dinh dưỡng', slug: 'hat-dinh-duong' }

const detail = (over: Partial<ProductDetail> = {}): ProductDetail => ({
  id: 2,
  name: 'Mắc ca size 26–28 mm',
  slug: 'mac-ca-26-28',
  shortDescription: null,
  description: 'Mắc ca nguyên vỏ, hạt to, chắc.',
  origin: 'Đắk Lắk',
  shelfLife: null,
  ingredients: null,
  storageInstructions: null,
  price: 200_000,
  regularPrice: 200_000,
  discountPercent: null,
  promotionEndsAt: null,
  weightGrams: 500,
  active: true,
  stockStatus: { status: 'IN_STOCK', quantity: null },
  maxPurchasable: 10,
  imageUrl: null,
  images: [],
  nutritionPer100g: { calories: 450, protein: 13, fat: 20, carbs: 55, fiber: 9 },
  category: CATEGORY,
  ...over,
})

const summary = (id: number, name: string): ProductSummary => ({
  id,
  name,
  slug: `sp-${id}`,
  shortDescription: null,
  price: 100_000,
  regularPrice: 100_000,
  discountPercent: null,
  promotionEndsAt: null,
  weightGrams: 500,
  imageUrl: null,
  calories: null,
  protein: null,
  stockStatus: { status: 'IN_STOCK', quantity: null },
  maxPurchasable: 10,
  category: CATEGORY,
})

const page = (items: ProductSummary[]): Page<ProductSummary> => ({ items, page: 0, size: 5, totalItems: items.length, totalPages: 1 })

function renderPage(product: ProductDetail, sameCategory: ProductSummary[]) {
  vi.spyOn(api, 'product').mockResolvedValue(product)
  const products = vi.spyOn(api, 'products').mockResolvedValue(page(sameCategory))
  const router = createMemoryRouter([{ path: '/san-pham/:slug', element: <ProductDetailPage /> }], {
    initialEntries: [`/san-pham/${product.slug}`],
  })
  render(<RouterProvider router={router} />)
  return products
}

/** Document order, which is the reading order on one column */
const before = (a: Element, b: Element) => (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  document.getElementById('initial-data')?.remove()
  resetInitialData()
})

/** What PageController writes into the page on the first load */
function embed(product: ProductDetail) {
  const script = document.createElement('script')
  script.type = 'application/json'
  script.id = 'initial-data'
  script.textContent = JSON.stringify({ type: 'product', slug: product.slug, data: product })
  document.head.append(script)
}

describe('ProductDetailPage', () => {
  it('puts the nutrition table after "Thêm vào giỏ hàng" and the promises, then up to four related products', async () => {
    const others = [summary(1, 'Mắc ca 22–25'), summary(3, 'Hạt điều'), summary(4, 'Óc chó'), summary(5, 'Hạnh nhân')]
    const products = renderPage(detail(), [others[0], summary(2, 'Mắc ca size 26–28 mm'), ...others.slice(1)])

    const addToCart = await screen.findByRole('button', { name: /Thêm vào giỏ/ })
    const promises = screen.getByRole('list', { name: 'Cam kết khi mua hàng' })
    const nutrition = screen.getByRole('heading', { name: 'Giá trị dinh dưỡng' })
    expect(before(addToCart, promises)).toBe(true)
    expect(before(promises, nutrition)).toBe(true)

    expect(within(promises).getAllByRole('link').map((a) => [a.textContent, a.getAttribute('href')])).toEqual([
      ['Giao hàng toàn quốc', '/chinh-sach-van-chuyen'],
      ['Đổi trả', '/chinh-sach-doi-tra'],
      ['Thanh toán khi nhận hàng', '/chinh-sach-van-chuyen'],
    ])

    const related = await screen.findByRole('region', { name: 'Sản phẩm liên quan' })
    expect(products).toHaveBeenCalledWith({ category: 'hat-dinh-duong', size: 5 }, expect.any(AbortSignal))
    // The current product is left out
    expect(within(related).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Mắc ca 22–25',
      'Hạt điều',
      'Óc chó',
      'Hạnh nhân',
    ])
    expect(before(nutrition, related)).toBe(true)
  })

  it('offers Shopee as a small link under "Thêm vào giỏ hàng", in a new tab; not for a discontinued product', async () => {
    renderPage(detail(), [])
    const addToCart = await screen.findByRole('button', { name: /Thêm vào giỏ/ })
    const shopee = screen.getByRole('link', { name: /Hoặc mua trên Shopee/ })
    expect(shopee.getAttribute('href')).toBe('https://shopee.vn/hatlanhstore')
    expect(shopee.getAttribute('target')).toBe('_blank')
    expect(shopee.getAttribute('rel')).toBe('noopener noreferrer')
    expect(before(addToCart, shopee)).toBe(true)
    expect(before(shopee, screen.getByRole('list', { name: 'Cam kết khi mua hàng' }))).toBe(true)
    cleanup()

    renderPage(detail({ active: false }), [])
    await screen.findByText('Sản phẩm này đã ngừng kinh doanh.')
    expect(screen.queryByRole('link', { name: /Shopee/ })).toBeNull()
  })

  it('shows the label information that is entered, and leaves the rest out', async () => {
    renderPage(detail({ shelfLife: '12 tháng kể từ ngày sản xuất', storageInstructions: 'Nơi khô ráo, đậy kín sau khi mở' }), [])

    expect(await screen.findByText('12 tháng kể từ ngày sản xuất')).toBeTruthy()
    expect(screen.getByText('Hạn sử dụng')).toBeTruthy()
    expect(screen.getByText('Nơi khô ráo, đậy kín sau khi mở')).toBeTruthy()
    expect(screen.queryByText('Thành phần')).toBeNull()
  })

  it('shows no label box when nothing is entered', async () => {
    renderPage(detail(), [])
    await screen.findByRole('button', { name: /Thêm vào giỏ/ })
    for (const label of ['Hạn sử dụng', 'Thành phần', 'Bảo quản']) expect(screen.queryByText(label)).toBeNull()
  })

  it('no nutrition figures and nothing else in the category: neither section is there', async () => {
    renderPage(detail({ nutritionPer100g: null }), [summary(2, 'Mắc ca size 26–28 mm')])

    await screen.findByRole('heading', { level: 1 })
    expect(screen.queryByRole('heading', { name: 'Giá trị dinh dưỡng' })).toBeNull()
    await waitFor(() => expect(api.products).toHaveBeenCalled())
    expect(screen.queryByRole('region', { name: 'Sản phẩm liên quan' })).toBeNull()
  })
})

describe('ProductDetailPage: first load', () => {
  it('shows the product the server embedded at once, then the fresh price from the API', async () => {
    const embedded = detail({ name: 'Mắc ca 500g', price: 200_000 })
    embed(embedded)
    let answer: (p: ProductDetail) => void = () => {}
    vi.spyOn(api, 'product').mockImplementation(() => new Promise((resolve) => (answer = resolve)))
    vi.spyOn(api, 'products').mockResolvedValue(page([]))
    const router = createMemoryRouter([{ path: '/san-pham/:slug', element: <ProductDetailPage /> }], {
      initialEntries: [`/san-pham/${embedded.slug}`],
    })
    render(<RouterProvider router={router} />)
    // No spinner while the request runs: the embedded product is there
    expect(screen.getByRole('heading', { level: 1, name: 'Mắc ca 500g' })).toBeTruthy()
    expect(screen.queryByRole('status')).toBeNull()
    // The weight already in the name is not repeated in the title
    await waitFor(() => expect(document.title).toMatch(/^Mắc ca 500g – 200\.000\s?₫ \| /))

    await act(async () => answer({ ...embedded, price: 180_000, regularPrice: 200_000, discountPercent: 10 }))
    await waitFor(() => expect(document.title).toMatch(/^Mắc ca 500g – 180\.000\s?₫ \| /))
  })
})
