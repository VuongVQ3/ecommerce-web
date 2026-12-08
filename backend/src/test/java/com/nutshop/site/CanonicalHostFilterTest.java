package com.nutshop.site;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class CanonicalHostFilterTest {

	private static MockHttpServletResponse run(String siteUrl, String host, String method, String uri, String query)
			throws Exception {
		var request = new MockHttpServletRequest(method, uri);
		request.setServerName(host);
		request.addHeader("Host", host);
		request.setQueryString(query);
		var response = new MockHttpServletResponse();
		var chain = new MockFilterChain();
		new CanonicalHostFilter(new SiteProperties(siteUrl, null, null)).doFilter(request, response, chain);
		if (chain.getRequest() != null) {
			response.setStatus(299); // reached the application
		}
		return response;
	}

	@Test
	void renderAddressMovesToTheShopDomainWithPathAndQuery() throws Exception {
		var response = run("https://hat-lanh.com", "hat-lanh.onrender.com", "GET", "/danh-muc/hat-dinh-duong",
				"sort=price_asc&page=2");
		assertThat(response.getStatus()).isEqualTo(301);
		assertThat(response.getHeader("Location")).isEqualTo("https://hat-lanh.com/danh-muc/hat-dinh-duong?sort=price_asc&page=2");

		// Encoded path kept as sent, no query → no "?"
		response = run("https://hat-lanh.com/", "HAT-LANH.ONRENDER.COM:443", "HEAD", "/blog/b%C3%A0i-vi%E1%BA%BFt", null);
		assertThat(response.getStatus()).isEqualTo(301);
		assertThat(response.getHeader("Location")).isEqualTo("https://hat-lanh.com/blog/b%C3%A0i-vi%E1%BA%BFt");
	}

	@Test
	void otherMethodsGet308SoTheyKeepTheirMethod() throws Exception {
		var response = run("https://hat-lanh.com", "hat-lanh.onrender.com", "POST", "/api/cart/validate", null);
		assertThat(response.getStatus()).isEqualTo(308);
		assertThat(response.getHeader("Location")).isEqualTo("https://hat-lanh.com/api/cart/validate");
	}

	@Test
	void healthCheckTheShopDomainAndAnOnrenderSiteUrlAreLeftAlone() throws Exception {
		assertThat(run("https://hat-lanh.com", "hat-lanh.onrender.com", "GET", "/api/health", null).getStatus()).isEqualTo(299);
		assertThat(run("https://hat-lanh.com", "hat-lanh.com", "GET", "/san-pham", null).getStatus()).isEqualTo(299);
		assertThat(run("https://hat-lanh.com", "onrender.com.evil.example", "GET", "/", null).getStatus()).isEqualTo(299);
		// SITE_URL is the Render address itself: nowhere better to go (no loop)
		assertThat(run("https://hat-lanh.onrender.com", "hat-lanh.onrender.com", "GET", "/", null).getStatus()).isEqualTo(299);
	}

	@Test
	void recognisesRenderHosts() {
		assertThat(CanonicalHostFilter.isRender("hat-lanh.onrender.com")).isTrue();
		assertThat(CanonicalHostFilter.isRender("Hat-Lanh.OnRender.com:8080")).isTrue();
		assertThat(CanonicalHostFilter.isRender("hat-lanh.com")).isFalse();
		assertThat(CanonicalHostFilter.isRender("onrender.com.example")).isFalse();
		assertThat(CanonicalHostFilter.isRender(null)).isFalse();
	}
}
