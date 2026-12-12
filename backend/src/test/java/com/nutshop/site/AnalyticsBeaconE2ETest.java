package com.nutshop.site;

import com.nutshop.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static com.nutshop.site.HtmlPagesAnalyticsTest.BUILT_INDEX;
import static com.nutshop.site.HtmlPagesAnalyticsTest.beacons;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Every page served from the production index.html: shop pages (also the cached product, category and list pages)
 * carry the Cloudflare Web Analytics beacon exactly once; the back office, the CMS, the account pages and the secret
 * links never do. The CSP lets the beacon load and report.
 */
@IntegrationTest
@Import(AnalyticsBeaconE2ETest.BuiltIndex.class)
class AnalyticsBeaconE2ETest {

	@TestConfiguration
	static class BuiltIndex {

		@Bean
		@Primary
		HtmlPages builtHtmlPages(SiteProperties site, PageMetaService meta, JsonMapper json) {
			return new HtmlPages(site, meta, json, BUILT_INDEX);
		}
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	private String html(String path) throws Exception {
		return mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
	}

	@Test
	void shopPagesCarryTheBeaconOncePrivatePagesNever() throws Exception {
		String slug = "mac-ca-" + UUID.randomUUID();
		long id = jdbc.queryForObject("""
				INSERT INTO products (category_id, name, slug, description, price, weight_grams, on_hand, reserved, active)
				VALUES ((SELECT id FROM categories WHERE slug = 'hat-dinh-duong'), 'Mắc ca thử', ?, 'Mắc ca.', 189000, 500,
				        10, 0, true)
				RETURNING id""", Long.class, slug);
		try {
			for (String path : new String[] { "/", "/san-pham", "/san-pham/" + slug, "/danh-muc/hat-dinh-duong", "/blog",
					"/lien-he", "/gio-hang", "/thanh-toan", "/tra-cuu-don-hang", "/san-pham/khong-co" }) {
				// Twice: the second answer of a cached page comes from PublicPageCache
				assertThat(beacons(html(path))).as(path).isEqualTo(1);
				assertThat(beacons(html(path))).as(path + " (again)").isEqualTo(1);
			}
		}
		finally {
			jdbc.update("DELETE FROM products WHERE id = ?", id);
		}
		for (String path : new String[] { "/admin", "/admin/don-hang", "/author", "/author/sites", "/author/preview?token=x",
				"/tai-khoan", "/tai-khoan/don-hang/HL123", "/don-hang/HL123?t=secret", "/xac-minh-email?token=x",
				"/dat-mat-khau?token=x", "/dat-hang-thanh-cong/HL123" }) {
			String page = html(path);
			assertThat(page).as(path).contains("<div id=\"root\">");
			assertThat(beacons(page)).as(path).isZero();
		}
	}

	@Test
	void pagesWithAnOrderCodeInTheAddressNeverPassItOnAsTheReferrer() throws Exception {
		for (String path : new String[] { "/tai-khoan", "/tai-khoan/don-hang/HL123", "/dat-hang-thanh-cong/HL123" }) {
			assertThat(mvc.perform(get(path)).andReturn().getResponse().getHeader("Referrer-Policy")).as(path)
				.isEqualTo("strict-origin");
		}
		assertThat(mvc.perform(get("/don-hang/HL123?t=x")).andReturn().getResponse().getHeader("Referrer-Policy"))
			.isEqualTo("no-referrer");
		assertThat(mvc.perform(get("/san-pham")).andReturn().getResponse().getHeader("Referrer-Policy"))
			.isEqualTo("strict-origin-when-cross-origin");
	}

	@Test
	void contentSecurityPolicyAllowsTheBeaconOnly() throws Exception {
		String csp = mvc.perform(get("/")).andReturn().getResponse().getHeader("Content-Security-Policy");
		assertThat(csp).contains("script-src 'self' https://challenges.cloudflare.com https://accounts.google.com/gsi/client "
				+ "https://static.cloudflareinsights.com;")
			.contains("connect-src 'self' https://accounts.google.com/gsi/ https://cloudflareinsights.com;")
			.contains("default-src 'self';");
	}
}
