package com.nutshop.site;

import com.nutshop.cart.CartProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Health check, public site settings, robots.txt and a sitemap built from the database. */
@RestController
public class SiteController {

	private static final Duration SITEMAP_TTL = Duration.ofHours(1);
	private static final MediaType XML_UTF8 = MediaType.parseMediaType("application/xml;charset=UTF-8");
	private static final MediaType TEXT_UTF8 = MediaType.parseMediaType("text/plain;charset=UTF-8");

	private final SiteProperties site;
	private final CartProperties cart;
	private final JdbcTemplate jdbc;
	private final Clock clock;
	private final PublicPageCache publicPages;

	private volatile String sitemap;
	private volatile Instant sitemapBuiltAt = Instant.EPOCH;

	public SiteController(SiteProperties site, CartProperties cart, JdbcTemplate jdbc, Clock clock,
			PublicPageCache publicPages) {
		this.publicPages = publicPages;
		this.site = site;
		this.cart = cart;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/**
	 * For Render's health check and the uptime monitor that keeps the service awake: "ok" as long as the app answers.
	 * It never touches the database, so pinging it every few minutes lets Neon suspend its compute while nobody uses
	 * the site (the free plan bills the hours it runs). Says nothing else about the server.
	 */
	@GetMapping("/api/health")
	public ResponseEntity<String> health() {
		return ResponseEntity.ok().contentType(TEXT_UTF8).cacheControl(CacheControl.noStore()).body("ok");
	}

	/**
	 * @param contact links for the floating contact button (null fields = not configured)
	 * @param social footer icons (null fields = not configured)
	 * @param policyVersion {@link PolicyVersion#CURRENT}: checkout compares it with the account's consent
	 * @param shipping what pages promise about standard shipping, from the same setting carts and orders charge
	 */
	public record SiteInfo(String siteUrl, Map<String, String> business, SiteProperties.Contact contact,
			SiteProperties.SocialLinks social, String policyVersion, Shipping shipping) {
	}

	/**
	 * @param fee standard shipping fee (VND) below the threshold; 0 = free on every order
	 * @param freeThreshold subtotal (VND) from which shipping is free; 0 = no threshold
	 */
	public record Shipping(long fee, long freeThreshold) {
	}

	/** Business details for the footer and contact page (only the filled-in fields), and the contact links. */
	@GetMapping("/api/site")
	public ResponseEntity<SiteInfo> info() {
		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic())
			.body(new SiteInfo(site.url(), site.business().filled(), site.business().contact(), site.socialLinks(),
					PolicyVersion.CURRENT, new Shipping(cart.shippingFee(), cart.freeShippingThreshold())));
	}

	/**
	 * Crawlers may read the public APIs the storefront pages load (Googlebot renders pages with JavaScript, and a
	 * blocked API leaves it an empty page); every other API (account, cart, orders, back office, CMS previews) stays
	 * closed. The Allow lines come first and are more specific than "Disallow: /api/", which wins for everything else.
	 */
	@GetMapping("/robots.txt")
	public ResponseEntity<String> robots() {
		String body = """
				User-agent: *
				Allow: /
				Allow: /api/products
				Allow: /api/categories
				Allow: /api/site
				Allow: /api/blog
				Allow: /api/content/pages
				Allow: /api/content/menu
				Allow: /api/content/fragments
				Disallow: /admin
				Disallow: /author
				Disallow: /tai-khoan
				Disallow: /thanh-toan
				Disallow: /don-hang/
				Disallow: /xac-minh-email
				Disallow: /dat-mat-khau
				Disallow: /api/auth/
				Disallow: /api/cart
				Disallow: /api/orders
				Disallow: /api/admin/
				Disallow: /api/author/
				Disallow: /api/content/preview/
				Disallow: /api/

				Sitemap: %s
				""".formatted(site.absolute("/sitemap.xml"));
		return ResponseEntity.ok()
			.contentType(TEXT_UTF8)
			.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
			.body(body);
	}

	/** Rebuilt at most once an hour; browsers and crawlers may also cache it for an hour. */
	@GetMapping("/sitemap.xml")
	public ResponseEntity<String> sitemap() {
		Instant now = clock.instant();
		String cached = sitemap;
		if (cached == null || sitemapBuiltAt.plus(SITEMAP_TTL).isBefore(now)) {
			cached = buildSitemap();
			sitemap = cached;
			sitemapBuiltAt = now;
		}
		return ResponseEntity.ok().contentType(XML_UTF8).cacheControl(CacheControl.maxAge(SITEMAP_TTL).cachePublic()).body(cached);
	}

	/**
	 * Publishing, unpublishing or deleting a blog post or CMS page shows up at once; tests see product changes too.
	 * The cached server-rendered pages (blog list and posts among them) are emptied as well.
	 */
	public void clearSitemapCache() {
		sitemap = null;
		publicPages.evictAll();
	}

	private String buildSitemap() {
		var xml = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8"?>
				<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
				""");
		url(xml, "/", null);
		url(xml, "/san-pham", null);
		jdbc.query("""
				SELECT c.slug, MAX(p.updated_at) AS lastmod
				FROM categories c JOIN products p ON p.category_id = c.id AND p.active AND p.price > 0
				GROUP BY c.id, c.slug ORDER BY c.id""",
				rs -> {
					var ts = rs.getTimestamp("lastmod");
					url(xml, "/danh-muc/" + rs.getString("slug"), ts == null ? null : ts.toInstant());
				});
		jdbc.query("SELECT slug, updated_at FROM products WHERE active AND price > 0 ORDER BY id",
				rs -> {
					url(xml, "/san-pham/" + rs.getString("slug"), rs.getTimestamp("updated_at").toInstant());
				});
		url(xml, "/blog", null);
		jdbc.query("SELECT slug, updated_at FROM blog_posts WHERE status = 'PUBLISHED' ORDER BY published_at DESC, id DESC",
				rs -> {
					url(xml, "/blog/" + rs.getString("slug"), rs.getTimestamp("updated_at").toInstant());
				});
		for (String path : PageMetaService.INDEXED_STATIC_PAGES) {
			url(xml, path, null);
		}
		// Published CMS pages inside their window, except those marked noindex
		jdbc.query("""
				SELECT p.path, p.published_at FROM site_pages p JOIN site_page_versions v ON v.id = p.published_version_id
				WHERE (p.publish_at IS NULL OR p.publish_at <= now()) AND (p.unpublish_at IS NULL OR p.unpublish_at > now())
				  AND (v.properties ->> 'noindex')::boolean IS NOT TRUE
				ORDER BY p.path""", rs -> {
			url(xml, rs.getString("path"), rs.getTimestamp("published_at").toInstant());
		});
		return xml.append("</urlset>\n").toString();
	}

	private void url(StringBuilder xml, String path, Instant lastmod) {
		xml.append("  <url><loc>").append(HtmlUtils.htmlEscape(site.absolute(path), "UTF-8")).append("</loc>");
		if (lastmod != null) {
			xml.append("<lastmod>")
				.append(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(lastmod.atOffset(ZoneOffset.UTC).withNano(0)))
				.append("</lastmod>");
		}
		xml.append("</url>\n");
	}
}
