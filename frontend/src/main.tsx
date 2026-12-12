import { StrictMode, type ComponentType } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter, Navigate, Outlet, RouterProvider, ScrollRestoration } from 'react-router'
import { AuthProvider } from './auth/AuthContext'
import RequireAuth from './auth/RequireAuth'
import { RequireRole } from './admin/RequireRole'
import { CartProvider } from './cart/CartContext'
import Layout from './components/Layout'
import PrivacyConsentPrompt from './components/PrivacyConsentPrompt'
import RecentOrdersSync from './components/RecentOrdersSync'
import { ToastProvider } from './components/Toast'
import BlogListPage from './pages/BlogListPage'
import BlogPostPage from './pages/BlogPostPage'
import CartPage from './pages/CartPage'
import './index.css'
import { AccountInfoPage, AccountLayout } from './pages/AccountPages'
import CheckoutPage from './pages/CheckoutPage'
import { MyOrderDetailPage, MyOrdersPage, OrderLookupPage, OrderSuccessPage } from './pages/OrderPages'
import { LoginPage } from './pages/AuthPages'
import { ContactPage, ReturnPolicyPage, ShippingPolicyPage, TermsPage } from './pages/PolicyPages'
import { RegisterPage } from './pages/RegisterPage'
import HomePage from './pages/HomePage'
import NotFoundPage from './pages/NotFoundPage'
import { ForgotPasswordPage, ResetPasswordPage } from './pages/PasswordResetPages'
import ProductDetailPage from './pages/ProductDetailPage'
import { AcceptInvitePage, ChangePasswordPage } from './pages/PasswordPages'
import ProductsPage from './pages/ProductsPage'
import TrackOrderPage from './pages/TrackOrderPage'
import { leaveAnalytics } from './lib/leaveAnalytics'
import VerifyEmailPage from './pages/VerifyEmailPage'

/** Admin pages are loaded on demand, so shoppers never download them. */
const page = (load: () => Promise<{ default: ComponentType }>) => async () => ({ Component: (await load()).default })

const router = createBrowserRouter([
  {
    // AuthProvider lives inside the router so it can redirect to the login page when a session expires
    element: (
      <AuthProvider>
        <ToastProvider>
          {/* New page → top; Back/Forward → where the visitor was (positions kept per history entry) */}
          <ScrollRestoration />
          <RecentOrdersSync />
          <PrivacyConsentPrompt />
          <Outlet />
        </ToastProvider>
      </AuthProvider>
    ),
    children: [
      {
        // /admin/*: STAFF and ADMIN only, with its own sidebar layout
        path: '/admin',
        // Not seen by Cloudflare Web Analytics: entered from a shop page, it is loaded afresh without the beacon
        loader: leaveAnalytics,
        element: <RequireAuth roles={['STAFF', 'ADMIN']} />,
        children: [
          {
            lazy: page(() => import('./admin/AdminLayout')),
            children: [
              { index: true, lazy: page(() => import('./admin/DashboardPage')) },
              { path: 'don-hang', lazy: page(() => import('./admin/OrdersPage')) },
              { path: 'don-hang/:code', lazy: page(() => import('./admin/OrderDetailPage')) },
              { path: 'kho', lazy: page(() => import('./admin/InventoryPage')) },
              {
                // Catalogue: ADMIN only (STAFF handles orders and stock)
                element: <RequireRole roles={['ADMIN']} />,
                children: [
                  { path: 'san-pham', lazy: page(() => import('./admin/ProductsPage')) },
                  { path: 'san-pham/moi', lazy: page(() => import('./admin/ProductFormPage')) },
                  { path: 'san-pham/:id', lazy: page(() => import('./admin/ProductFormPage')) },
                  { path: 'danh-muc', lazy: page(() => import('./admin/CategoriesPage')) },
                  { path: 'khuyen-mai', lazy: page(() => import('./admin/PromotionsPage')) },
                  { path: 'nguoi-dung', lazy: page(() => import('./admin/UsersPage')) },
                  { path: 'nguoi-dung/:id', lazy: page(() => import('./admin/UserDetailPage')) },
                  { path: 'nhat-ky', lazy: page(() => import('./admin/AuditLogPage')) },
                  { path: 'blog', lazy: page(() => import('./admin/BlogPostsPage')) },
                  { path: 'blog/moi', lazy: page(() => import('./admin/BlogFormPage')) },
                  { path: 'blog/:id', lazy: page(() => import('./admin/BlogFormPage')) },
                ],
              },
              { path: '*', element: <NotFoundPage /> },
            ],
          },
        ],
      },
      {
        // /author/*: CMS Author environment (STAFF and ADMIN), its own layout; what each may do comes from the API
        path: '/author',
        loader: leaveAnalytics,
        element: <RequireAuth roles={['STAFF', 'ADMIN']} />,
        children: [
          {
            lazy: page(() => import('./author/AuthorLayout')),
            children: [
              { index: true, lazy: page(() => import('./author/AuthorHomePage')) },
              { path: 'sites', lazy: page(() => import('./author/sites/SitesPage')) },
              { path: 'sites/:id', lazy: page(() => import('./author/sites/PageEditorPage')) },
              { path: 'assets', lazy: page(() => import('./author/assets/AssetsPage')) },
              { path: 'assets/:id', lazy: page(() => import('./author/assets/AssetDetailPage')) },
              { path: 'fragments', lazy: page(() => import('./author/fragments/FragmentsPage')) },
              { path: 'fragments/new', lazy: page(() => import('./author/fragments/FragmentEditorPage')) },
              { path: 'fragments/models', lazy: page(() => import('./author/fragments/ModelsPage')) },
              { path: 'fragments/models/:id', lazy: page(() => import('./author/fragments/ModelEditorPage')) },
              { path: 'fragments/:id', lazy: page(() => import('./author/fragments/FragmentEditorPage')) },
              { path: '*', element: <NotFoundPage /> },
            ],
          },
        ],
      },
      {
        element: (
          <CartProvider>
            <Layout />
          </CartProvider>
        ),
        children: [
          { path: '/', element: <HomePage /> },
          { path: '/san-pham', element: <ProductsPage /> },
          { path: '/san-pham/:slug', element: <ProductDetailPage /> },
          { path: '/blog', element: <BlogListPage /> },
          { path: '/blog/:slug', element: <BlogPostPage /> },
          { path: '/dang-nhap', element: <LoginPage /> },
          { path: '/dang-ky', element: <RegisterPage /> },
          { path: '/quen-mat-khau', element: <ForgotPasswordPage /> },
          { path: '/dat-lai-mat-khau', element: <ResetPasswordPage /> },
          { path: '/gio-hang', element: <CartPage /> },
          { path: '/thanh-toan', element: <CheckoutPage /> },
          // Order pages (the order code is in the address) are never seen by Cloudflare Web Analytics: leaveAnalytics
          { path: '/dat-hang-thanh-cong/:code', loader: leaveAnalytics, element: <OrderSuccessPage /> },
          { path: '/tra-cuu-don-hang', element: <OrderLookupPage /> },
          { path: '/don-hang/:code', loader: leaveAnalytics, element: <TrackOrderPage /> },
          { path: '/xac-minh-email', element: <VerifyEmailPage /> },
          { path: '/dat-mat-khau', element: <AcceptInvitePage /> },
          { path: '/danh-muc/:slug', element: <ProductsPage /> },
          { path: '/dieu-khoan-giao-dich', element: <TermsPage /> },
          // Terms and privacy are one page now (the server answers these two with a 301 as well)
          { path: '/dieu-khoan-su-dung', element: <Navigate to="/dieu-khoan-giao-dich" replace /> },
          { path: '/chinh-sach-bao-mat', element: <Navigate to="/dieu-khoan-giao-dich#bao-mat" replace /> },
          { path: '/chinh-sach-doi-tra', element: <ReturnPolicyPage /> },
          { path: '/chinh-sach-van-chuyen', element: <ShippingPolicyPage /> },
          { path: '/lien-he', element: <ContactPage /> },
          // A CMS page's working copy for whoever holds the preview link (no sign-in), in the site's own layout
          { path: '/author/preview', lazy: page(() => import('./pages/CmsPreviewPage')) },
          {
            // /tai-khoan/*: signed-in users only
            element: <RequireAuth />,
            children: [
              {
                path: '/tai-khoan',
                element: <AccountLayout />,
                children: [
                  { index: true, element: <AccountInfoPage /> },
                  { path: 'don-hang', element: <MyOrdersPage /> },
                  { path: 'don-hang/:code', loader: leaveAnalytics, element: <MyOrderDetailPage /> },
                  { path: 'doi-mat-khau', element: <ChangePasswordPage /> },
                  { path: '*', element: <NotFoundPage /> },
                ],
              },
            ],
          },
          // Last: a published CMS page at this address, else "page not found" (loaded on demand)
          { path: '*', lazy: page(() => import('./pages/CmsPage')) },
        ],
      },
    ],
  },
])

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <RouterProvider router={router} />
  </StrictMode>,
)
