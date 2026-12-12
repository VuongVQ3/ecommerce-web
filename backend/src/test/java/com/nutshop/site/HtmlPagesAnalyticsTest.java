package com.nutshop.site;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The Cloudflare Web Analytics beacon of the production index.html: once on public pages, never on private ones. */
class HtmlPagesAnalyticsTest {

	/** What `npm run build` writes (frontend/vite.config.ts, lib/cfAnalytics.ts), trimmed */
	static final String BUILT_INDEX = """
			<!doctype html>
			<html lang="vi">
			  <head>
			    <script type="module" crossorigin src="/assets/index-abc.js"></script>
			    <!--app-head--><title>Hạt Lành</title><!--/app-head-->
			  </head>
			  <body>
			    <div id="root"><!--app-body--><!--/app-body--></div>
			  <!--cf-analytics--><script defer src="https://static.cloudflareinsights.com/beacon.min.js" data-cf-beacon='{"token":"46518d9300ae46b0ba90b51f9f101b7e","spa":true}'></script><!--/cf-analytics-->
			  </body>
			</html>
			""";

	static final String BEACON = "static.cloudflareinsights.com/beacon.min.js";

	private final SiteProperties site = new SiteProperties("https://hat-lanh.com", null, null);

	private final HtmlPages pages = new HtmlPages(site, new PageMetaService(site), JsonMapper.builder().build(), BUILT_INDEX);

	static int beacons(String html) {
		return html.split(java.util.regex.Pattern.quote(BEACON), -1).length - 1;
	}

	@Test
	void publicPagesCarryTheBeaconOnce() {
		PageMeta home = PageMetaService.STATIC_PAGES.get("/");
		String html = pages.render(home, org.springframework.http.HttpStatus.OK).getBody();
		assertThat(beacons(html)).isEqualTo(1);
		assertThat(html).contains("\"token\":\"46518d9300ae46b0ba90b51f9f101b7e\",\"spa\":true");
		// With content for crawlers and initial data as well
		assertThat(beacons(pages.html(home, "<main>Mắc ca</main>", java.util.Map.of("type", "product")))).isEqualTo(1);
	}

	@Test
	void privatePagesHaveNoBeaconNorMarkers() {
		String html = pages.renderPrivate(PageMeta.privatePage("Quản trị | Hạt Lành", "/admin"), org.springframework.http.HttpStatus.OK)
			.getBody();
		assertThat(beacons(html)).isZero();
		assertThat(html).doesNotContain("cf-analytics").contains("</div>\n  </body>");
	}

	@Test
	void removesEveryMarkedBlock() {
		assertThat(HtmlPages.withoutAnalytics("a\n  <!--cf-analytics-->x<!--/cf-analytics-->\nb<!--cf-analytics-->y<!--/cf-analytics-->"))
			.isEqualTo("a\nb");
		assertThat(HtmlPages.withoutAnalytics("no beacon")).isEqualTo("no beacon");
		assertThatThrownBy(() -> HtmlPages.withoutAnalytics("<!--cf-analytics-->x")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void theBeaconMustComeAfterTheAppRoot() {
		String wrong = BUILT_INDEX.replace("<!--app-head-->", "<!--cf-analytics--><script></script><!--/cf-analytics--><!--app-head-->");
		assertThatThrownBy(() -> new HtmlPages(site, new PageMetaService(site), JsonMapper.builder().build(), wrong))
			.isInstanceOf(IllegalStateException.class);
	}
}
