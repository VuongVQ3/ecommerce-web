package com.nutshop.site;

import com.nutshop.IntegrationTest;
import com.nutshop.auth.AuthCookies;
import com.nutshop.auth.TokenService;
import com.nutshop.product.PricingService;
import com.nutshop.security.RateLimiter;
import com.nutshop.user.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.metrics.IMetricsTracker;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import testsupport.RegisterJson;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The server-rendered pages kept in memory (as in production, 15 minutes): a cached page opens no database connection
 * (so a crawler at night does not wake Neon), and an admin change to a product or a promotion shows at once.
 */
@IntegrationTest
@TestPropertySource(properties = "app.public-pages.ttl=PT15M")
@Import(PublicPageCacheE2ETest.CountConnections.class)
class PublicPageCacheE2ETest {

	/** Connections handed out by the pool since the start */
	static final AtomicInteger ACQUIRED = new AtomicInteger();

	@TestConfiguration
	static class CountConnections {

		@Bean
		static BeanPostProcessor countAcquisitions() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessBeforeInitialization(Object bean, String name) {
					if (bean instanceof HikariDataSource pool) {
						pool.setMetricsTrackerFactory((poolName, stats) -> new IMetricsTracker() {
							@Override
							public void recordConnectionAcquiredNanos(long elapsed) {
								ACQUIRED.incrementAndGet();
							}
						});
					}
					return bean;
				}
			};
		}
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	UserRepository users;

	@Autowired
	TokenService tokens;

	@Autowired
	List<RateLimiter> limiters;

	@Autowired
	PublicPageCache cache;

	@BeforeEach
	void reset() {
		limiters.forEach(RateLimiter::reset);
		cache.evictAll();
	}

	private String html(String path) throws Exception {
		return mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private Cookie admin() throws Exception {
		String email = "admin-cache-" + UUID.randomUUID() + "@example.com";
		mvc.perform(json(post("/api/auth/register"), RegisterJson.of("Admin Cache", email, "matkhau123")))
			.andExpect(status().isCreated());
		jdbc.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", email);
		return new Cookie(AuthCookies.ACCESS_COOKIE, tokens.issueAccessToken(users.findByEmail(email).orElseThrow()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.header("X-Requested-With", "XMLHttpRequest").contentType(MediaType.APPLICATION_JSON).content(body);
	}

	@Test
	void cachedPagesOpenNoConnectionAndAdminChangesShowAtOnce() throws Exception {
		Long categoryId = jdbc.queryForObject("SELECT id FROM categories WHERE slug = 'hat-dinh-duong'", Long.class);
		String slug = "hat-cache-" + UUID.randomUUID();
		long id = jdbc.queryForObject("""
				INSERT INTO products (category_id, name, slug, description, price, weight_grams, on_hand, reserved, active)
				VALUES (?, 'Hạt cache', ?, 'Hạt thử bộ nhớ đệm.', 189000, 500, 10, 0, true) RETURNING id""", Long.class,
				categoryId, slug);
		Cookie admin = admin();
		try {
			assertThat(html("/san-pham/" + slug)).contains("<h1>Hạt cache</h1>").contains("<strong>189.000₫</strong>");
			assertThat(html("/danh-muc/hat-dinh-duong")).contains(">Hạt cache</a>");
			assertThat(html("/san-pham")).contains(">Hạt cache</a>");

			// Served from memory: not a single connection taken from the pool
			int before = ACQUIRED.get();
			for (String path : new String[] { "/san-pham/" + slug, "/danh-muc/hat-dinh-duong", "/san-pham" }) {
				html(path);
			}
			assertThat(ACQUIRED.get()).isEqualTo(before);

			// A plain SQL change is not seen (that is the cache) ...
			jdbc.update("UPDATE products SET name = 'Hạt sửa ngầm' WHERE id = ?", id);
			assertThat(html("/san-pham/" + slug)).contains("<h1>Hạt cache</h1>");

			// ... an admin edit is, on every page showing the product
			mvc.perform(json(put("/api/admin/products/" + id), """
					{"name":"Hạt mới","slug":"%s","categoryId":%d,"description":"Hạt thử bộ nhớ đệm.","price":199000,"weightGrams":500,
					 "calories":500,"protein":20,"fat":40,"carbs":20,"fiber":10,"lowStockThreshold":10}""".formatted(slug, categoryId))
				.cookie(admin)).andExpect(status().isOk());
			assertThat(html("/san-pham/" + slug)).contains("<h1>Hạt mới</h1>").contains("<strong>199.000₫</strong>");
			assertThat(html("/danh-muc/hat-dinh-duong")).contains(">Hạt mới</a>").doesNotContain(">Hạt cache</a>");

			// A promotion started from the admin shows its price at once
			var today = LocalDate.now(PricingService.VIETNAM).atStartOfDay(PricingService.VIETNAM).toInstant();
			mvc.perform(json(post("/api/admin/promotions"), """
					{"productId":%d,"salePrice":159000,"startsAt":"%s","endsAt":"%s"}"""
				.formatted(id, today, today.plus(3, ChronoUnit.DAYS))).cookie(admin)).andExpect(status().isCreated());
			assertThat(html("/san-pham/" + slug)).contains("<strong>159.000₫</strong>").contains("199.000₫</s>");
			assertThat(html("/san-pham")).contains("<strong>159.000₫</strong>");
		}
		finally {
			jdbc.update("DELETE FROM product_promotions WHERE product_id = ?", id);
			jdbc.update("DELETE FROM products WHERE id = ?", id);
			cache.evictAll();
		}
	}
}
