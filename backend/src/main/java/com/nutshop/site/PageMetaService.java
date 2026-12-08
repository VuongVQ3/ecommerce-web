package com.nutshop.site;

import com.nutshop.blog.BlogDtos.BlogPostDetail;
import com.nutshop.product.Category;
import com.nutshop.product.PricingService;
import com.nutshop.product.Product;
import com.nutshop.product.ProductImage;
import com.nutshop.product.ShortDescription;

import org.springframework.stereotype.Service;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Titles, descriptions and structured data per route, shared by server rendering and the sitemap. */
@Service
public class PageMetaService {

	public static final String BRAND = "Hạt Lành";
	public static final String DEFAULT_DESCRIPTION = "Hạt Lành – mắc ca, hạt điều, hạnh nhân, óc chó, bánh hạt, xoài sấy và"
			+ " mật ong. Gói 500 g, giao hàng toàn quốc, thanh toán khi nhận hàng.";
	private static final int DESCRIPTION_MAX = 155;

	/** Public, indexable pages that are not products or categories. */
	public static final Map<String, PageMeta> STATIC_PAGES = staticPages();
	public static final List<String> INDEXED_STATIC_PAGES = STATIC_PAGES.entrySet()
		.stream()
		.filter(e -> !e.getValue().noindex() && !e.getKey().equals("/") && !e.getKey().equals("/san-pham"))
		.map(Map.Entry::getKey)
		.toList();

	private final SiteProperties site;

	public PageMetaService(SiteProperties site) {
		this.site = site;
	}

	private static Map<String, PageMeta> staticPages() {
		Map<String, PageMeta> pages = new LinkedHashMap<>();
		pages.put("/", PageMeta.page(BRAND + " – Hạt dinh dưỡng & đặc sản chọn lọc", DEFAULT_DESCRIPTION, "/"));
		pages.put("/san-pham", PageMeta.page("Tất cả sản phẩm | " + BRAND,
				"Mắc ca, hạt điều, hạnh nhân, óc chó, bánh thuyền hạt, xoài sấy, mật ong… lọc theo danh mục, gói 500 g."
						+ " Giao hàng toàn quốc, thanh toán khi nhận hàng.",
				"/san-pham"));
		// Titles and descriptions as in frontend/src/pages/PolicyPages.tsx
		pages.put("/chinh-sach-doi-tra", PageMeta.page("Chính sách đổi trả và Đồng kiểm | " + BRAND,
				"Đồng kiểm khi nhận hàng, điều kiện, thời hạn và cách đổi trả sản phẩm tại " + BRAND + ".", "/chinh-sach-doi-tra"));
		pages.put("/chinh-sach-van-chuyen", PageMeta.page("Chính sách vận chuyển và Giao nhận | " + BRAND,
				"Phương thức, thời gian, phí giao hàng và điều kiện miễn phí giao hàng của " + BRAND + ".",
				"/chinh-sach-van-chuyen"));
		PageMeta terms = PageMeta.page("Điều khoản giao dịch chung và Chính sách bảo mật | " + BRAND,
				"Điều khoản đặt hàng, thanh toán, huỷ đơn, khiếu nại và cách " + BRAND
						+ " thu thập, sử dụng, bảo vệ thông tin cá nhân.",
				"/dieu-khoan-giao-dich");
		pages.put("/dieu-khoan-giao-dich", terms);
		// Merged into /dieu-khoan-giao-dich: still served (the app redirects there), noindex, og:url to the new page
		PageMeta merged = new PageMeta(terms.title(), terms.description(), terms.canonicalPath(), null, "website", true,
				List.of());
		pages.put("/dieu-khoan-su-dung", merged);
		pages.put("/chinh-sach-bao-mat", merged);
		pages.put("/lien-he", PageMeta.page("Liên hệ | " + BRAND,
				"Địa chỉ, hotline/Zalo, email, giờ làm việc và fanpage của " + BRAND + ".", "/lien-he"));
		pages.put("/tra-cuu-don-hang", PageMeta.page("Tra cứu đơn hàng | " + BRAND,
				"Tra cứu tình trạng đơn hàng bằng mã đơn và số điện thoại.", "/tra-cuu-don-hang"));
		for (var p : List.of(new String[] { "/dang-nhap", "Đăng nhập" }, new String[] { "/dang-ky", "Đăng ký" },
				new String[] { "/quen-mat-khau", "Quên mật khẩu" }, new String[] { "/dat-lai-mat-khau", "Đặt lại mật khẩu" },
				new String[] { "/gio-hang", "Giỏ hàng" }, new String[] { "/thanh-toan", "Thanh toán" })) {
			pages.put(p[0], PageMeta.privatePage(p[1] + " | " + BRAND, p[0]));
		}
		return Collections.unmodifiableMap(pages);
	}

	public PageMeta notFound(String path) {
		return new PageMeta("Không tìm thấy trang | " + BRAND, DEFAULT_DESCRIPTION, path, null, "website", true, List.of());
	}

	/** A category with nothing on sale is not indexed (its page only says so). */
	public PageMeta category(Category category, long productsOnSale) {
		String path = "/danh-muc/" + category.getSlug();
		Map<String, Object> breadcrumb = breadcrumb(List.of(crumb("Trang chủ", "/"), crumb("Sản phẩm", "/san-pham"),
				crumb(category.getName(), path)));
		return new PageMeta(category.getName() + " | " + BRAND,
				truncate(category.getName() + " tại " + BRAND + ": gói 500 g, chọn lọc kỹ, giao hàng toàn quốc, thanh toán"
						+ " khi nhận hàng."),
				path, null, "website", productsOnSale == 0, List.of(breadcrumb));
	}

	/**
	 * "Hạnh nhân sấy 500g – 189.000₫ | Hạt Lành", the short description (typed or derived, see ShortDescription), the primary image and
	 * schema.org Product + BreadcrumbList.
	 */
	public PageMeta product(Product p, List<ProductImage> images, PricingService.Price current) {
		String path = "/san-pham/" + p.getSlug();
		String title = nameWithWeight(p.getName(), p.getWeightGrams()) + " – " + price(current.price()) + " | " + BRAND;
		List<String> imageUrls = images.stream().map(i -> ogImage(i.getUrl())).toList();
		if (imageUrls.isEmpty() && p.getImageUrl() != null) {
			imageUrls = List.of(ogImage(p.getImageUrl()));
		}
		String image = imageUrls.isEmpty() ? defaultImage() : imageUrls.getFirst();
		boolean inStock = p.isActive() && p.availableQuantity() > 0;

		Map<String, Object> offer = new LinkedHashMap<>();
		offer.put("@type", "Offer");
		offer.put("url", site.absolute(path));
		offer.put("price", current.price());
		if (current.promotionEndsAt() != null) {
			offer.put("priceValidUntil", current.promotionEndsAt().atZone(PricingService.VIETNAM).toLocalDate().toString());
		}
		offer.put("priceCurrency", "VND");
		offer.put("availability", inStock ? "https://schema.org/InStock" : "https://schema.org/OutOfStock");
		offer.put("itemCondition", "https://schema.org/NewCondition");

		Map<String, Object> product = new LinkedHashMap<>();
		product.put("@context", "https://schema.org");
		product.put("@type", "Product");
		product.put("name", p.getName());
		product.put("image", imageUrls.isEmpty() ? List.of(image) : imageUrls);
		product.put("description", p.getDescription());
		product.put("sku", "HL-" + p.getId());
		product.put("brand", Map.of("@type", "Brand", "name", BRAND));
		product.put("category", p.getCategory().getName());
		product.put("offers", offer);

		Map<String, Object> breadcrumb = breadcrumb(List.of(crumb("Trang chủ", "/"), crumb("Sản phẩm", "/san-pham"),
				crumb(p.getCategory().getName(), "/danh-muc/" + p.getCategory().getSlug()), crumb(p.getName(), path)));
		return new PageMeta(title, ShortDescription.of(p), path, image, "product", false,
				List.of(product, breadcrumb));
	}

	public PageMeta blogIndex() {
		return PageMeta.page("Blog | " + BRAND, BLOG_DESCRIPTION, "/blog");
	}

	public static final String BLOG_DESCRIPTION = "Bài viết của " + BRAND + " về các loại hạt: cách chọn, bảo quản, chế"
			+ " biến món ngon và ăn hạt mỗi ngày sao cho hợp lý.";

	/** "Title | Hạt Lành", the excerpt, the cover cropped to 1200x630, schema.org BlogPosting + BreadcrumbList. */
	public PageMeta blogPost(BlogPostDetail post) {
		String path = "/blog/" + post.slug();
		String image = post.coverImageUrl() == null ? defaultImage() : ogImage(post.coverImageUrl());
		String description = truncate(post.excerpt());

		Map<String, Object> organization = new LinkedHashMap<>();
		organization.put("@type", "Organization");
		organization.put("name", BRAND);
		organization.put("url", site.absolute("/"));
		Map<String, Object> publisher = new LinkedHashMap<>(organization);
		Map<String, Object> logo = new LinkedHashMap<>();
		logo.put("@type", "ImageObject");
		logo.put("url", site.absolute("/apple-touch-icon.png"));
		publisher.put("logo", logo);

		Map<String, Object> article = new LinkedHashMap<>();
		article.put("@context", "https://schema.org");
		article.put("@type", "BlogPosting");
		article.put("headline", post.title());
		article.put("description", description);
		article.put("image", List.of(image));
		if (post.publishedAt() != null) {
			article.put("datePublished", post.publishedAt().toString());
		}
		article.put("dateModified", post.updatedAt().toString());
		article.put("author", organization);
		article.put("publisher", publisher);
		Map<String, Object> page = new LinkedHashMap<>();
		page.put("@type", "WebPage");
		page.put("@id", site.absolute(path));
		article.put("mainEntityOfPage", page);

		Map<String, Object> breadcrumb = breadcrumb(List.of(crumb("Trang chủ", "/"), crumb("Blog", "/blog"),
				crumb(post.title(), path)));
		return new PageMeta(post.title() + " | " + BRAND, description, path, image, "article", false,
				List.of(article, breadcrumb));
	}

	public String defaultImage() {
		return site.absolute("/og-default.png");
	}

	// ---- helpers ----------------------------------------------------------------------------------------------

	private Map<String, Object> crumb(String name, String path) {
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("name", name);
		item.put("item", site.absolute(path));
		return item;
	}

	private static Map<String, Object> breadcrumb(List<Map<String, Object>> items) {
		List<Object> list = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("@type", "ListItem");
			entry.put("position", i + 1);
			entry.putAll(items.get(i));
			list.add(entry);
		}
		Map<String, Object> breadcrumb = new LinkedHashMap<>();
		breadcrumb.put("@context", "https://schema.org");
		breadcrumb.put("@type", "BreadcrumbList");
		breadcrumb.put("itemListElement", list);
		return breadcrumb;
	}

	/** 1200x630 crop from Cloudinary (as JPEG, which every social network accepts). */
	static String ogImage(String url) {
		int at = url.indexOf("/image/upload/");
		if (at < 0 || !url.contains("res.cloudinary.com")) {
			return url;
		}
		int cut = at + "/image/upload/".length();
		return url.substring(0, cut) + "c_fill,w_1200,h_630,q_auto,f_jpg/" + url.substring(cut);
	}

	/** At most 155 characters, cut at a word boundary with an ellipsis. */
	static String truncate(String text) {
		String clean = text == null ? "" : text.replaceAll("\\s+", " ").trim();
		if (clean.length() <= DESCRIPTION_MAX) {
			return clean;
		}
		String cut = clean.substring(0, DESCRIPTION_MAX - 1);
		int space = cut.lastIndexOf(' ');
		if (space > DESCRIPTION_MAX / 2) {
			cut = cut.substring(0, space);
		}
		return cut.replaceAll("[\\s,.;:–-]+$", "") + "…";
	}

	static String price(long vnd) {
		return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(vnd) + "₫";
	}

	/** A weight written in a name: "500g", "500 g", "1kg", "1,5 kg", "250gr", "100 gram" (not "5 gói"). */
	private static final Pattern WEIGHT_IN_NAME = Pattern.compile("\\d+(?:[.,]\\d+)?\\s*(?:kg|gr|gram|gam|g)(?!\\w)",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

	/**
	 * "Hạnh nhân sấy 500g" for a name without a weight; the name as is when it already has one ("Mắc ca 500g"
	 * never becomes "Mắc ca 500g 500g"). Same rule as frontend/src/lib/format.ts nameWithWeight.
	 */
	public static String nameWithWeight(String name, Integer grams) {
		if (grams == null || grams <= 0 || WEIGHT_IN_NAME.matcher(name).find()) {
			return name;
		}
		return name + " " + weight(grams);
	}

	static String weight(Integer grams) {
		if (grams == null || grams <= 0) {
			return "";
		}
		if (grams < 1000) {
			return grams + "g";
		}
		return (grams % 1000 == 0 ? String.valueOf(grams / 1000) : String.valueOf(grams / 1000.0)) + "kg";
	}
}
