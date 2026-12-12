package com.nutshop.site;

import com.nutshop.blog.BlogService;
import com.nutshop.common.PageResponse;
import com.nutshop.common.Slugs;
import com.nutshop.product.CategoryRepository;
import com.nutshop.product.CategorySlugHistory;
import com.nutshop.product.PricingService;
import com.nutshop.product.ProductImageRepository;
import com.nutshop.product.ProductRepository;
import com.nutshop.product.ProductDtos.CategoryListing;
import com.nutshop.product.ProductDtos.ProductDetail;
import com.nutshop.product.ProductDtos.ProductSummary;
import com.nutshop.product.ProductService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The React app's routes, rendered with page-specific meta tags. Only these paths return the app with 200; anything
 * else that is not a static file gets the app's 404 page with status 404 (see NotFoundAdvice). Keep in sync with
 * frontend/src/main.tsx (PageRoutesTest checks every route there).
 */
@Controller
public class PageController {

	static final int BLOG_INDEX_LINKS = 24;
	/** Products linked from a category page or /san-pham (the whole catalogue fits) */
	static final int LIST_LINKS = 48;
	/** Same as PAGE_SIZE in frontend/src/pages/ProductsPage.tsx: the first page the app shows, sent as initial data */
	static final int LIST_PAGE_SIZE = 12;

	private final HtmlPages pages;
	private final PageMetaService meta;
	private final ProductRepository products;
	private final ProductImageRepository images;
	private final CategoryRepository categories;
	private final PricingService pricing;
	private final ProductService productService;
	private final CategorySlugHistory categorySlugs;
	private final BlogService blog;
	private final PublicPageCache cache;
	private final TransactionTemplate readOnly;

	public PageController(HtmlPages pages, PageMetaService meta, ProductRepository products,
			ProductImageRepository images, CategoryRepository categories, PricingService pricing,
			ProductService productService, CategorySlugHistory categorySlugs, BlogService blog, PublicPageCache cache,
			PlatformTransactionManager txManager) {
		this.blog = blog;
		this.cache = cache;
		this.readOnly = new TransactionTemplate(txManager);
		this.readOnly.setReadOnly(true);
		this.productService = productService;
		this.categorySlugs = categorySlugs;
		this.pages = pages;
		this.meta = meta;
		this.products = products;
		this.categories = categories;
		this.images = images;
		this.pricing = pricing;
	}

	@GetMapping({ "/", "/chinh-sach-doi-tra", "/chinh-sach-bao-mat", "/chinh-sach-van-chuyen", "/dieu-khoan-su-dung",
			"/dieu-khoan-giao-dich", "/lien-he", "/tra-cuu-don-hang", "/dang-nhap", "/dang-ky", "/quen-mat-khau", "/dat-lai-mat-khau",
			"/gio-hang", "/thanh-toan" })
	public ResponseEntity<String> staticPage(HttpServletRequest request) {
		return pages.render(PageMetaService.STATIC_PAGES.get(request.getRequestURI()), HttpStatus.OK);
	}

	/** The old filter link /san-pham?category=x moves permanently to the category page. */
	@GetMapping("/san-pham")
	public ResponseEntity<String> products(@RequestParam(required = false) String category, HttpServletRequest request) {
		if (category != null && Slugs.isValid(category)) {
			String target = UriComponentsBuilder.fromPath("/danh-muc/" + category)
				.query(request.getQueryString())
				.replaceQueryParam("category")
				.build()
				.toUriString();
			return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY).header(HttpHeaders.LOCATION, target).build();
		}
		return cached("products", request, () -> {
			var products = productService.search(null, null, null, 0, LIST_LINKS);
			var all = productService.listCategories();
			return pages.page(PageMetaService.STATIC_PAGES.get("/san-pham"), HttpStatus.OK,
					ProductHtml.list("Tất cả sản phẩm", null, products.items(), all), listData("", products, all),
					endOfPromotions(products.items()));
		});
	}

	/**
	 * Missing or hidden products are a real 404 (also for crawlers). The page carries the product's text for crawlers
	 * and the API's answer as initial data (the app shows it at once, then refreshes price and stock).
	 */
	@GetMapping("/san-pham/{slug}")
	public ResponseEntity<String> product(@PathVariable String slug, HttpServletRequest request) {
		return cached("product:" + slug, request, () -> {
			var current = products.findBySlug(slug);
			if (current.isEmpty()) {
				// Old address (the product was renamed): permanent redirect, query string kept
				var moved = productService.activeByOldSlug(slug);
				if (moved.isPresent()) {
					return PublicPageCache.Page.redirect("/san-pham/" + moved.get().getSlug());
				}
			}
			return current.filter(p -> p.isActive()).map(p -> {
				ProductDetail detail = productService.getBySlug(slug);
				return pages.page(meta.product(p, images.findByProductIdOrderByPrimaryDescPositionAsc(p.getId()),
						pricing.priceOf(p)), HttpStatus.OK, ProductHtml.product(detail),
						Map.of("type", "product", "slug", detail.slug(), "data", detail), detail.promotionEndsAt());
			}).orElseGet(() -> pages.notFoundPage(request.getRequestURI()));
		});
	}

	/** An old slug (renamed category, e.g. hat-mix-granola) moves permanently to the current one. */
	@GetMapping("/danh-muc/{slug}")
	public ResponseEntity<String> category(@PathVariable String slug, HttpServletRequest request) {
		return cached("category:" + slug, request, () -> {
			var current = categories.findBySlug(slug);
			if (current.isPresent()) {
				var category = current.get();
				long onSale = categories.countOnSale(category.getId());
				var all = productService.listCategories();
				if (onSale == 0) {
					// The app shows "nothing on sale yet" from its own request: no initial data
					return pages.page(meta.category(category, 0), HttpStatus.OK,
							ProductHtml.list(category.getName(), null, List.of(), all), null, null);
				}
				var products = productService.search(slug, null, null, 0, LIST_LINKS);
				return pages.page(meta.category(category, onSale), HttpStatus.OK,
						ProductHtml.list(category.getName(), null, products.items(), all), listData(slug, products, all),
						endOfPromotions(products.items()));
			}
			return categorySlugs.currentSlugFor(slug)
				.map(now -> PublicPageCache.Page.redirect("/danh-muc/" + now))
				.orElseGet(() -> pages.notFoundPage(request.getRequestURI()));
		});
	}

	/** Newest posts as plain links inside #root, so crawlers without JavaScript can follow them. */
	@GetMapping("/blog")
	public ResponseEntity<String> blog(HttpServletRequest request) {
		return cached("blog", request,
				() -> pages.page(meta.blogIndex(), HttpStatus.OK, BlogHtml.index(blog.latest(BLOG_INDEX_LINKS)), null, null));
	}

	/**
	 * A published post: its text inside #root (readable without JavaScript) and the API's answer as initial data,
	 * so the app shows it without a second request. Old slug → 301; drafts and unknown slugs → real 404.
	 */
	@GetMapping("/blog/{slug}")
	public ResponseEntity<String> blogPost(@PathVariable String slug, HttpServletRequest request) {
		return cached("blog:" + slug, request, () -> {
			var current = blog.publishedBySlug(slug);
			if (current.isEmpty()) {
				var moved = blog.publishedByOldSlug(slug);
				if (moved.isPresent()) {
					return PublicPageCache.Page.redirect("/blog/" + moved.get().getSlug());
				}
			}
			return current.map(blog::detail)
				.map(post -> pages.page(meta.blogPost(post), HttpStatus.OK, BlogHtml.post(post),
						Map.of("type", "blogPost", "slug", post.slug(), "data", post), null))
				.orElseGet(() -> pages.notFoundPage(request.getRequestURI()));
		});
	}

	/**
	 * The page from {@link PublicPageCache}, built in a read-only transaction on a miss: a hit opens no database
	 * connection at all. A redirect keeps the request's query string.
	 */
	private ResponseEntity<String> cached(String key, HttpServletRequest request, Supplier<PublicPageCache.Page> build) {
		return cache.get(key, () -> readOnly.execute(status -> build.get()), page -> {
			if (page.location() == null) {
				return pages.respond(page);
			}
			String target = UriComponentsBuilder.fromPath(page.location()).query(request.getQueryString()).build().toUriString();
			return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY).header(HttpHeaders.LOCATION, target).build();
		});
	}

	/**
	 * What ProductsPage would load first (page 1, default order, LIST_PAGE_SIZE) and the category chips, for
	 * initial data: the list shows at once, then refreshes.
	 */
	private static Map<String, Object> listData(String categorySlug, PageResponse<ProductSummary> links,
			List<CategoryListing> categories) {
		var first = links.items().stream().limit(LIST_PAGE_SIZE).toList();
		int totalPages = (int) ((links.totalItems() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE);
		var page = new PageResponse<>(first, 0, LIST_PAGE_SIZE, links.totalItems(), totalPages);
		return Map.of("type", "productList", "slug", categorySlug, "data",
				Map.of("products", page, "categories", categories));
	}

	/** The listed prices stop being true when the first running promotion among them ends. */
	private static Instant endOfPromotions(List<ProductSummary> items) {
		return items.stream().map(ProductSummary::promotionEndsAt).filter(Objects::nonNull).min(Instant::compareTo).orElse(null);
	}

	/**
	 * Old "order placed" address (bookmarks, old emails; the app forwards it to the order). The order code is in the
	 * address: no analytics beacon, and links from it tell other pages only the site (see {@link #orderCodeInAddress}).
	 */
	@GetMapping("/dat-hang-thanh-cong/{code}")
	public ResponseEntity<String> orderPlaced(HttpServletRequest request) {
		return orderCodeInAddress(pages.renderPrivate(
				PageMeta.privatePage("Đặt hàng thành công | " + PageMetaService.BRAND, request.getRequestURI()), HttpStatus.OK));
	}

	/**
	 * Pages whose address (or the address the app moves to inside them, /tai-khoan/don-hang/{code}) holds an order code:
	 * "Referrer-Policy: strict-origin", so a page opened from them, on this site too, learns only https://hat-lanh.com/
	 * and the Cloudflare Web Analytics beacon of that page never reports the code as its referrer.
	 */
	private static ResponseEntity<String> orderCodeInAddress(ResponseEntity<String> page) {
		return ResponseEntity.status(page.getStatusCode())
			.headers(h -> {
				h.addAll(page.getHeaders());
				h.set("Referrer-Policy", "strict-origin");
			})
			.body(page.getBody());
	}

	/**
	 * Guest tracking page: the URL carries a secret token (?t=), so the page is never indexed, never cached and
	 * never sends a Referer header to other sites.
	 */
	@GetMapping("/don-hang/{code}")
	public ResponseEntity<String> trackOrder(HttpServletRequest request) {
		return secret(pages.renderPrivate(PageMeta.privatePage("Theo dõi đơn hàng | " + PageMetaService.BRAND,
				request.getRequestURI()), HttpStatus.OK));
	}

	@GetMapping("/xac-minh-email")
	public ResponseEntity<String> verifyEmail(HttpServletRequest request) {
		return secret(pages.renderPrivate(PageMeta.privatePage("Xác minh email | " + PageMetaService.BRAND,
				request.getRequestURI()), HttpStatus.OK));
	}

	/** Staff invitation link (?token=): same treatment as the other secret links. */
	@GetMapping("/dat-mat-khau")
	public ResponseEntity<String> acceptInvite(HttpServletRequest request) {
		return secret(pages.renderPrivate(PageMeta.privatePage("Đặt mật khẩu | " + PageMetaService.BRAND,
				request.getRequestURI()), HttpStatus.OK));
	}

	private static ResponseEntity<String> secret(ResponseEntity<String> page) {
		return ResponseEntity.status(page.getStatusCode())
			.headers(h -> {
				h.addAll(page.getHeaders());
				h.setCacheControl(CacheControl.noStore());
				h.set("Referrer-Policy", "no-referrer");
			})
			.body(page.getBody());
	}

	/** Signed-in areas: guarded by the app and the API; never indexed. */
	@GetMapping({ "/tai-khoan", "/tai-khoan/**" })
	public ResponseEntity<String> account(HttpServletRequest request) {
		return orderCodeInAddress(pages.renderPrivate(
				PageMeta.privatePage("Tài khoản | " + PageMetaService.BRAND, request.getRequestURI()), HttpStatus.OK));
	}

	@GetMapping({ "/admin", "/admin/**" })
	public ResponseEntity<String> admin(HttpServletRequest request) {
		return pages.renderPrivate(PageMeta.privatePage("Quản trị | " + PageMetaService.BRAND, request.getRequestURI()),
				HttpStatus.OK);
	}

	/**
	 * Preview of a CMS page's working copy: the token in ?token= is the proof (no sign-in), so like the other secret
	 * links it is never cached, never indexed and never sends a Referer. May be framed by the page editor (same
	 * origin, see SecurityConfig).
	 */
	@GetMapping("/author/preview")
	public ResponseEntity<String> authorPreview(HttpServletRequest request) {
		return secret(pages.renderPrivate(PageMeta.privatePage("Xem trước | " + PageMetaService.BRAND, request.getRequestURI()),
				HttpStatus.OK));
	}

	/** CMS Author environment: guarded by the app and the API; never indexed (robots.txt, not in the sitemap). */
	@GetMapping({ "/author", "/author/**" })
	public ResponseEntity<String> author(HttpServletRequest request) {
		return pages.renderPrivate(PageMeta.privatePage("Author | " + PageMetaService.BRAND, request.getRequestURI()),
				HttpStatus.OK);
	}

	/** Old address of the terms page (now terms of sale and privacy policy in one page). */
	@GetMapping("/dieu-khoan")
	public ResponseEntity<Void> oldTerms() {
		return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY).header(HttpHeaders.LOCATION, "/dieu-khoan-giao-dich").build();
	}
}
