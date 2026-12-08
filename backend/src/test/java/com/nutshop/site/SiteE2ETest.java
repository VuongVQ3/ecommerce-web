package com.nutshop.site;

import com.nutshop.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Server-rendered meta, robots/sitemap, 404 handling, health and security headers. */
@IntegrationTest
class SiteE2ETest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	SiteController siteController;

	private String html(String path) throws Exception {
		return mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
	}

	private long hiddenProduct(String name, String slug) {
		return jdbc.queryForObject("""
				INSERT INTO products (category_id, name, slug, description, price, weight_grams, on_hand, reserved, active,
				                      calories, protein, fat, carbs, fiber)
				VALUES (1, ?, ?, 'Mô tả <b>đậm</b> & "trích dẫn" </script>', 99000, 250, 5, 0, false, 500, 20, 40, 20, 10)
				RETURNING id""", Long.class, name, slug);
	}

	/** On sale in "Hạt dinh dưỡng" (the V2 sample products are hidden since V17); delete it afterwards. */
	private long productOnSale(String name, String slug) {
		return jdbc.queryForObject("""
				INSERT INTO products (category_id, name, slug, description, price, weight_grams, on_hand, reserved, active)
				VALUES ((SELECT id FROM categories WHERE slug = 'hat-dinh-duong'), ?, ?, 'Mắc ca nguyên vỏ.', 189000, 500,
				        10, 0, true)
				RETURNING id""", Long.class, name, slug);
	}

	@Test
	void productPageHasMetaOpenGraphAndJsonLdWithoutJavaScript() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca thử", slug);
		try {
			checkProductPage(slug);
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	private void checkProductPage(String slug) throws Exception {
		mvc.perform(get("/san-pham/" + slug))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
			.andExpect(header().string("Cache-Control", "no-cache"));
		String page = html("/san-pham/" + slug);
		assertThat(page).contains("<title>Mắc ca thử 500g – 189.000₫ | Hạt Lành</title>")
			.contains("<link rel=\"canonical\" href=\"http://localhost:8080/san-pham/" + slug + "\" />")
			.contains("<meta property=\"og:type\" content=\"product\" />")
			.contains("<meta property=\"og:image\" content=\"http://localhost:8080/og-default.png\" />")
			.contains("<meta name=\"twitter:card\" content=\"summary_large_image\" />")
			.contains("<script type=\"application/ld+json\">")
			.contains("\"@type\":\"Product\"")
			.contains("\"price\":189000")
			.contains("\"priceCurrency\":\"VND\"")
			.contains("\"availability\":\"https://schema.org/InStock\"")
			.contains("\"@type\":\"BreadcrumbList\"")
			.contains("http://localhost:8080/danh-muc/hat-dinh-duong")
			.doesNotContain("noindex");
		String description = page.replaceAll("(?s).*<meta name=\"description\" content=\"([^\"]*)\".*", "$1");
		assertThat(description.length()).isLessThanOrEqualTo(160);
	}

	@Test
	void productPageCarriesItsTextForCrawlersWithoutJavaScript() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca thử", slug);
		jdbc.update("""
				UPDATE products SET origin = 'Đắk Lắk', short_description = 'Mắc ca nứt vỏ sẵn.', image_url = ?,
				    description = E'Giới thiệu:\nHạt to, béo.\n\nBảo quản:\nNơi khô ráo.' WHERE id = ?""",
				"https://res.cloudinary.com/demo/image/upload/v1/mac-ca.jpg", id);
		try {
			String page = html("/san-pham/" + slug);
			String root = page.substring(page.indexOf("<div id=\"root\">"));
			assertThat(root).contains("<h1>Mắc ca thử</h1>")
				.contains("<strong>189.000₫</strong>")
				.contains("<dt>Khối lượng</dt><dd>500g</dd>")
				.contains("<dt>Xuất xứ</dt><dd>Đắk Lắk</dd>")
				.contains("<p class=\"ssr-lead\">Mắc ca nứt vỏ sẵn.</p>")
				.contains("<h2>Giới thiệu</h2><p>Hạt to, béo.</p>")
				.contains("<h2>Bảo quản</h2><p>Nơi khô ráo.</p>")
				.contains("alt=\"Mắc ca thử\"")
				.contains("src=\"https://res.cloudinary.com/demo/image/upload/f_auto,q_auto,w_800/v1/mac-ca.jpg\"")
				.contains("<a href=\"/danh-muc/hat-dinh-duong\">Hạt dinh dưỡng</a>");
			// The app starts from the same product (initial data), so nothing jumps
			assertThat(page).contains("<script type=\"application/json\" id=\"initial-data\">").contains("\"type\":\"product\"").contains("\"slug\":\"" + slug + "\"");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void aWeightAlreadyInTheNameIsNotRepeatedInTheTitle() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca 500g", slug);
		try {
			assertThat(html("/san-pham/" + slug)).contains("<title>Mắc ca 500g – 189.000₫ | Hạt Lành</title>")
				.doesNotContain("500g 500g");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void categoryPageAndProductListLinkToEveryProduct() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca liệt kê", slug);
		try {
			for (String path : new String[] { "/danh-muc/hat-dinh-duong", "/san-pham" }) {
				String page = html(path);
				String root = page.substring(page.indexOf("<div id=\"root\">"));
				assertThat(root).as(path).contains("<a href=\"/san-pham/" + slug + "\">Mắc ca liệt kê</a>")
					.contains("<strong>189.000₫</strong> / 500g")
					.contains("<a href=\"/danh-muc/hat-dinh-duong\">Hạt dinh dưỡng</a>");
				assertThat(page).as(path).contains("\"type\":\"productList\"").contains("\"size\":12");
			}
			assertThat(html("/danh-muc/hat-dinh-duong")).contains("<h1>Hạt dinh dưỡng</h1>");
			assertThat(html("/san-pham")).contains("<h1>Tất cả sản phẩm</h1>");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void productMetaDescriptionIsTheShortDescriptionOrTheFirstParagraph() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca thử", slug);
		try {
			assertThat(html("/san-pham/" + slug)).contains("<meta name=\"description\" content=\"Mắc ca nguyên vỏ.\" />");
			jdbc.update("UPDATE products SET short_description = 'Mắc ca Đắk Lắk, nứt vỏ sẵn.' WHERE id = ?", id);
			assertThat(html("/san-pham/" + slug))
				.contains("<meta name=\"description\" content=\"Mắc ca Đắk Lắk, nứt vỏ sẵn.\" />");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void missingAndHiddenProductsAreReal404s() throws Exception {
		mvc.perform(get("/san-pham/khong-co-san-pham-nay"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
			.andExpect(content().string(containsString("Không tìm thấy trang")))
			.andExpect(content().string(containsString("noindex")));

		String slug = "an-" + UUID.randomUUID();
		long id = hiddenProduct("Sản phẩm ẩn", slug);
		try {
			mvc.perform(get("/san-pham/" + slug)).andExpect(status().isNotFound());
			mvc.perform(get("/api/products/" + slug)).andExpect(status().isNotFound());
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void valuesAreEscapedInHtmlAndJsonLd() throws Exception {
		String slug = "xss-" + UUID.randomUUID();
		long id = hiddenProduct("Hạt <script>alert(1)</script> \"x\" & y", slug);
		jdbc.update("UPDATE products SET active = true WHERE id = ?", id);
		try {
			String page = html("/san-pham/" + slug);
			assertThat(page).doesNotContain("<script>alert(1)")
				.doesNotContain("<b>đậm</b>")
				.contains("Hạt &lt;script&gt;alert(1)&lt;/script&gt; &quot;x&quot; &amp; y")
				.contains("\\u003cscript\\u003ealert(1)\\u003c/script\\u003e");
			// Exactly the JSON-LD and initial-data script elements close; the description's "</script>" did not break out
			assertThat(page.split("</script>", -1).length - 1).isEqualTo(3);
			// The text for crawlers is escaped too
			assertThat(page).contains("<h1>Hạt &lt;script&gt;alert(1)&lt;/script&gt; &quot;x&quot; &amp; y</h1>")
				.contains("Mô tả &lt;b&gt;đậm&lt;/b&gt; &amp; &quot;trích dẫn&quot; &lt;/script&gt;");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
	}

	@Test
	void categoryAndStaticPagesHaveTheirOwnTitles() throws Exception {
		// Nothing on sale there: the page exists but is not indexed
		assertThat(html("/danh-muc/hat-sieu-thuc-pham")).contains("<title>Hạt siêu thực phẩm | Hạt Lành</title>")
			.contains("noindex");
		long id = productOnSale("Mắc ca thử", "cat-" + UUID.randomUUID());
		try {
			assertThat(html("/danh-muc/hat-dinh-duong")).contains("<title>Hạt dinh dưỡng | Hạt Lành</title>")
				.contains("href=\"http://localhost:8080/danh-muc/hat-dinh-duong\"")
				.doesNotContain("noindex");
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
		mvc.perform(get("/danh-muc/khong-co")).andExpect(status().isNotFound());
		// Renamed in V17: the old address moves permanently, query kept
		mvc.perform(get("/danh-muc/hat-mix-granola?sort=price_asc"))
			.andExpect(status().isMovedPermanently())
			.andExpect(header().string("Location", "/danh-muc/hat-mix-ngu-coc?sort=price_asc"));
		assertThat(html("/danh-muc/hat-mix-ngu-coc")).contains("<title>Hạt mix &amp; ngũ cốc | Hạt Lành</title>");
		assertThat(html("/")).contains("<title>Hạt Lành – Hạt dinh dưỡng &amp; đặc sản chọn lọc</title>");
		assertThat(html("/chinh-sach-doi-tra")).contains("<title>Chính sách đổi trả và Đồng kiểm | Hạt Lành</title>");
		assertThat(html("/dieu-khoan-giao-dich"))
			.contains("<title>Điều khoản giao dịch chung và Chính sách bảo mật | Hạt Lành</title>");
		// Merged into /dieu-khoan-giao-dich: still served for the app's redirect, noindex, og:url points to the new page
		assertThat(html("/chinh-sach-bao-mat")).contains("noindex").contains("/dieu-khoan-giao-dich\"");
		assertThat(html("/lien-he")).contains("<title>Liên hệ | Hạt Lành</title>");
		assertThat(html("/gio-hang")).contains("noindex");
		assertThat(html("/admin/don-hang")).contains("noindex");

		mvc.perform(get("/san-pham?category=hat-dinh-duong&sort=price_asc"))
			.andExpect(status().isMovedPermanently())
			.andExpect(header().string("Location", "/danh-muc/hat-dinh-duong?sort=price_asc"));
		mvc.perform(get("/dieu-khoan"))
			.andExpect(status().isMovedPermanently())
			.andExpect(header().string("Location", "/dieu-khoan-giao-dich"));
	}

	@Test
	void unknownPathsAre404ByKind() throws Exception {
		mvc.perform(get("/khong-ton-tai"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
		mvc.perform(get("/api/khong-ton-tai"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		mvc.perform(get("/khong-co.png"))
			.andExpect(status().isNotFound())
			.andExpect(content().string(not(containsString("<html"))));
		mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
		// Existing endpoints still require sign-in
		mvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/orders")).andExpect(status().isUnauthorized());
	}

	@Test
	void robotsAndSitemap() throws Exception {
		mvc.perform(get("/robots.txt"))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
			.andExpect(content().string(containsString("Disallow: /admin")))
			.andExpect(content().string(containsString("Disallow: /tai-khoan")))
			.andExpect(content().string(containsString("Disallow: /thanh-toan")))
			.andExpect(content().string(containsString("Disallow: /api/")))
			// The public APIs the storefront pages load are open to crawlers (Googlebot renders with JavaScript)
			.andExpect(content().string(containsString("Allow: /api/products\n")))
			.andExpect(content().string(containsString("Allow: /api/categories\n")))
			.andExpect(content().string(containsString("Allow: /api/site\n")))
			.andExpect(content().string(containsString("Allow: /api/blog\n")))
			.andExpect(content().string(containsString("Allow: /api/content/pages\n")))
			// ... the private ones are not
			.andExpect(content().string(containsString("Disallow: /api/auth/\n")))
			.andExpect(content().string(containsString("Disallow: /api/cart\n")))
			.andExpect(content().string(containsString("Disallow: /api/orders\n")))
			.andExpect(content().string(containsString("Disallow: /api/admin/\n")))
			.andExpect(content().string(containsString("Disallow: /api/content/preview/\n")))
			.andExpect(content().string(containsString("Sitemap: http://localhost:8080/sitemap.xml")));

		String slug = "an-" + UUID.randomUUID();
		long id = hiddenProduct("Ẩn khỏi sitemap", slug);
		String onSale = "ban-" + UUID.randomUUID();
		long saleId = productOnSale("Mắc ca thử", onSale);
		siteController.clearSitemapCache();
		try {
			mvc.perform(get("/sitemap.xml"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
				.andExpect(header().string("Cache-Control", "max-age=3600, public"))
				.andExpect(content().string(startsWith("<?xml")))
				.andExpect(content().string(containsString("<loc>http://localhost:8080/san-pham/" + onSale + "</loc><lastmod>")))
				.andExpect(content().string(containsString("<loc>http://localhost:8080/danh-muc/hat-dinh-duong</loc>")))
				// Categories with nothing on sale are left out
				.andExpect(content().string(not(containsString("/danh-muc/banh-thanh-hat<"))))
				.andExpect(content().string(not(containsString("/danh-muc/hat-sieu-thuc-pham<"))))
				.andExpect(content().string(containsString("<loc>http://localhost:8080/chinh-sach-doi-tra</loc>")))
				.andExpect(content().string(containsString("<loc>http://localhost:8080/dieu-khoan-giao-dich</loc>")))
				.andExpect(content().string(not(containsString("/chinh-sach-bao-mat<"))))
				.andExpect(content().string(not(containsString("/dieu-khoan-su-dung<"))))
				.andExpect(content().string(not(containsString(slug))))
				.andExpect(content().string(not(containsString("/gio-hang"))));
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id IN (?, ?)", id, saleId);
		}
	}

	@Test
	void healthIsPublicAndSaysOnlyOk() throws Exception {
		mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(content().string("ok"))
			.andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(head("/api/health")).andExpect(status().isOk());
		mvc.perform(get("/api/site")).andExpect(status().isOk()).andExpect(jsonPath("$.business").isMap())
			.andExpect(jsonPath("$.contact").isMap())
			.andExpect(jsonPath("$.social").isMap())
			.andExpect(jsonPath("$.policyVersion").value(PolicyVersion.CURRENT))
			// The shipping promise on pages comes from the setting carts and orders charge
			.andExpect(jsonPath("$.shipping.fee").value(30_000))
			.andExpect(jsonPath("$.shipping.freeThreshold").value(199_000));
	}

	@Test
	void renderAddressRedirectsToTheSiteUrlExceptTheHealthCheck() throws Exception {
		mvc.perform(get("/san-pham?sort=price_asc").header("Host", "hat-lanh.onrender.com")
			.with(r -> { r.setServerName("hat-lanh.onrender.com"); return r; }))
			.andExpect(status().isMovedPermanently())
			.andExpect(header().string("Location", "http://localhost:8080/san-pham?sort=price_asc"));
		mvc.perform(get("/api/health").header("Host", "hat-lanh.onrender.com")
			.with(r -> { r.setServerName("hat-lanh.onrender.com"); return r; }))
			.andExpect(status().isOk())
			.andExpect(content().string("ok"));
		// The shop's own address is served as usual
		mvc.perform(get("/san-pham")).andExpect(status().isOk());
	}

	@Test
	void securityHeaders() throws Exception {
		mvc.perform(get("/"))
			.andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
			.andExpect(header().string("Content-Security-Policy", containsString("https://res.cloudinary.com")))
			.andExpect(header().string("Content-Security-Policy", containsString("https://fonts.googleapis.com")))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
	}

	/** Every route of the React app (frontend/src/main.tsx) must be served by PageController, not 404. */
	@Test
	void everyFrontendRouteIsServed() throws Exception {
		String slug = "route-" + UUID.randomUUID();
		long id = productOnSale("Mắc ca thử", slug);
		String postSlug = "bai-" + UUID.randomUUID();
		jdbc.update("""
				INSERT INTO blog_posts (title, slug, excerpt, content, cover_image_url, cover_image_alt, status, published_at)
				VALUES ('Bài thử', ?, 'Tóm tắt.', 'Nội dung.', 'https://example.org/a.jpg', 'Ảnh', 'PUBLISHED', now())""",
				postSlug);
		String routes = Files.readString(Path.of("../frontend/src/main.tsx"));
		Matcher m = Pattern.compile("path: '([^']+)'").matcher(routes);
		List<String> paths = new ArrayList<>();
		while (m.find()) {
			String path = m.group(1);
			if (path.equals("*")) {
				continue;
			}
			// Children of /admin, /author and /tai-khoan are relative: they belong to the closest parent above them
			if (!path.startsWith("/")) {
				String parent = null;
				int parentAt = -1;
				for (String candidate : List.of("/admin", "/author", "/tai-khoan")) {
					int at = routes.indexOf("path: '" + candidate + "'");
					if (at >= 0 && at < m.start() && at > parentAt) {
						parent = candidate;
						parentAt = at;
					}
				}
				path = parent + "/" + path;
			}
			paths.add(path.replace(":slug", path.startsWith("/danh-muc") ? "hat-dinh-duong"
					: path.startsWith("/blog") ? postSlug : slug)
				.replace(":code", "HL2610130000")
				.replace(":id", "1"));
		}
		assertThat(paths).contains("/", "/san-pham", "/danh-muc/hat-dinh-duong", "/lien-he", "/admin/don-hang",
				"/author", "/author/assets", "/tai-khoan/doi-mat-khau");
		try {
			for (String path : paths) {
				int status = mvc.perform(get(path)).andReturn().getResponse().getStatus();
				assertThat(status).as(path).isEqualTo(200);
			}
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
			jdbc.update("DELETE FROM blog_posts WHERE slug = ?", postSlug);
		}
	}
}
