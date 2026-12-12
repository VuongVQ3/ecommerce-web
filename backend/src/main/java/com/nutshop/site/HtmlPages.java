package com.nutshop.site;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Serves the React app's index.html with a &lt;head&gt; written for the requested page, so crawlers and link previews
 * see the right title, description, canonical URL, Open Graph tags and JSON-LD without running JavaScript.
 * <p>
 * index.html marks the replaceable part with {@code <!--app-head-->…<!--/app-head-->} (the defaults inside are what
 * Vite's dev server shows), and the inside of {@code <div id="root">} with {@code <!--app-body-->…<!--/app-body-->}:
 * pages whose text matters to search engines (blog) write it there, and React replaces it when the app starts. Data
 * the app can start from without an API call goes into the head as {@code <script type="application/json"
 * id="initial-data">}. The file is read once. Without a frontend build (local dev, tests) a minimal page is used.
 * <p>
 * The production build puts the Cloudflare Web Analytics beacon before {@code </body>}, between
 * {@code <!--cf-analytics-->…<!--/cf-analytics-->} (frontend/src/lib/cfAnalytics.ts): private pages (back office,
 * CMS, account, secret links) are rendered without it ({@link #renderPrivate}).
 */
@Component
public class HtmlPages {

	static final String START = "<!--app-head-->";
	static final String END = "<!--/app-head-->";
	static final String BODY_START = "<!--app-body-->";
	static final String BODY_END = "<!--/app-body-->";
	static final String ANALYTICS_START = "<!--cf-analytics-->";
	static final String ANALYTICS_END = "<!--/cf-analytics-->";
	private static final MediaType HTML_UTF8 = MediaType.parseMediaType("text/html;charset=UTF-8");
	private static final String FALLBACK = """
			<!doctype html>
			<html lang="vi">
			  <head>
			    <meta charset="UTF-8" />
			    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
			    <!--app-head--><title>Hạt Lành</title><!--/app-head-->
			  </head>
			  <body>
			    <div id="root"><!--app-body--><!--/app-body--></div>
			  </body>
			</html>
			""";

	private final SiteProperties site;
	private final PageMetaService meta;
	private final JsonMapper json;
	private final String before;
	private final String between;
	private final String after;
	/** {@link #after} without the analytics beacon */
	private final String afterPrivate;

	@Autowired
	public HtmlPages(SiteProperties site, PageMetaService meta, JsonMapper json) {
		this(site, meta, json, load(new ClassPathResource("/static/index.html")));
	}

	HtmlPages(SiteProperties site, PageMetaService meta, JsonMapper json, String template) {
		this.site = site;
		this.meta = meta;
		this.json = json;
		int start = template.indexOf(START);
		int end = template.indexOf(END);
		if (start < 0 || end < start) {
			throw new IllegalStateException("index.html must contain " + START + " … " + END + " in <head>");
		}
		int bodyStart = template.indexOf(BODY_START);
		int bodyEnd = template.indexOf(BODY_END);
		if (bodyStart < end || bodyEnd < bodyStart) {
			throw new IllegalStateException("index.html must contain " + BODY_START + " … " + BODY_END + " in #root");
		}
		this.before = template.substring(0, start);
		this.between = template.substring(end + END.length(), bodyStart + BODY_START.length());
		this.after = template.substring(bodyEnd);
		this.afterPrivate = withoutAnalytics(after);
		if (!withoutAnalytics(before + between).equals(before + between)) {
			throw new IllegalStateException("The analytics beacon must come after #root in index.html");
		}
	}

	/** Removes every {@code <!--cf-analytics-->…<!--/cf-analytics-->} block (with the line break before it). */
	static String withoutAnalytics(String html) {
		var out = new StringBuilder();
		int from = 0;
		int start;
		while ((start = html.indexOf(ANALYTICS_START, from)) >= 0) {
			int end = html.indexOf(ANALYTICS_END, start);
			if (end < 0) {
				throw new IllegalStateException("index.html: " + ANALYTICS_START + " without " + ANALYTICS_END);
			}
			int cut = start;
			while (cut > from && (html.charAt(cut - 1) == ' ' || html.charAt(cut - 1) == '\t')) {
				cut--;
			}
			if (cut > from && html.charAt(cut - 1) == '\n') {
				cut--;
			}
			out.append(html, from, cut);
			from = end + ANALYTICS_END.length();
		}
		return out.append(html, from, html.length()).toString();
	}

	/** HTML pages are never cached: a new deploy must be picked up immediately (assets have hashed names). */
	public ResponseEntity<String> render(PageMeta page, HttpStatus status) {
		return render(page, status, "", null);
	}

	/** A page that is not counted by Cloudflare Web Analytics: back office, CMS, account, secret links. */
	public ResponseEntity<String> renderPrivate(PageMeta page, HttpStatus status) {
		return ResponseEntity.status(status)
			.contentType(HTML_UTF8)
			.cacheControl(CacheControl.noCache())
			.body(html(page, "", null, false));
	}

	/**
	 * @param body trusted HTML for crawlers inside #root (callers escape what they put in it)
	 * @param initialData serialized as JSON into {@code #initial-data}; null = none
	 */
	public ResponseEntity<String> render(PageMeta page, HttpStatus status, String body, Object initialData) {
		return ResponseEntity.status(status)
			.contentType(HTML_UTF8)
			.cacheControl(CacheControl.noCache())
			.body(html(page, body, initialData));
	}

	public ResponseEntity<String> notFound(String path) {
		return render(meta.notFound(path), HttpStatus.NOT_FOUND);
	}

	/** A page to keep in {@link PublicPageCache}; same HTML as {@link #render(PageMeta, HttpStatus, String, Object)}. */
	PublicPageCache.Page page(PageMeta page, HttpStatus status, String body, Object initialData, Instant validUntil) {
		return PublicPageCache.Page.html(status, html(page, body, initialData), validUntil);
	}

	PublicPageCache.Page notFoundPage(String path) {
		return page(meta.notFound(path), HttpStatus.NOT_FOUND, "", null, null);
	}

	/** A cached page as a response: the usual HTML headers, or the permanent redirect it recorded. */
	ResponseEntity<String> respond(PublicPageCache.Page page) {
		if (page.location() != null) {
			return ResponseEntity.status(page.status()).header(HttpHeaders.LOCATION, page.location()).build();
		}
		return ResponseEntity.status(page.status()).contentType(HTML_UTF8).cacheControl(CacheControl.noCache()).body(page.html());
	}

	String html(PageMeta page) {
		return html(page, "", null);
	}

	String html(PageMeta page, String body, Object initialData) {
		return html(page, body, initialData, true);
	}

	String html(PageMeta page, String body, Object initialData, boolean analytics) {
		String image = page.image() != null ? page.image() : meta.defaultImage();
		String url = site.absolute(page.canonicalPath());
		var head = new StringBuilder();
		head.append("<title>").append(esc(page.title())).append("</title>\n");
		tag(head, "name", "description", page.description());
		if (page.noindex()) {
			tag(head, "name", "robots", "noindex, nofollow");
		}
		else {
			head.append("    <link rel=\"canonical\" href=\"").append(esc(url)).append("\" />\n");
		}
		tag(head, "property", "og:site_name", PageMetaService.BRAND);
		tag(head, "property", "og:locale", "vi_VN");
		tag(head, "property", "og:type", page.ogType());
		tag(head, "property", "og:title", page.title());
		tag(head, "property", "og:description", page.description());
		tag(head, "property", "og:url", url);
		tag(head, "property", "og:image", image);
		tag(head, "name", "twitter:card", "summary_large_image");
		for (Object data : page.jsonLd()) {
			head.append("    <script type=\"application/ld+json\">").append(jsonForScript(data)).append("</script>\n");
		}
		if (initialData != null) {
			head.append("    <script type=\"application/json\" id=\"initial-data\">")
				.append(jsonForScript(initialData))
				.append("</script>\n");
		}
		return before + head.toString().stripTrailing() + between + (body == null ? "" : body)
				+ (analytics ? after : afterPrivate);
	}

	private static void tag(StringBuilder head, String attr, String key, String content) {
		head.append("    <meta ").append(attr).append("=\"").append(key).append("\" content=\"").append(esc(content)).append("\" />\n");
	}

	private static String esc(String value) {
		return HtmlUtils.htmlEscape(value == null ? "" : value, "UTF-8");
	}

	/** JSON inside a script element: "<" and friends are escaped so text like "</script>" cannot end the element. */
	private String jsonForScript(Object data) {
		return json.writeValueAsString(data).replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
	}

	private static String load(Resource resource) {
		if (!resource.exists()) {
			return FALLBACK;
		}
		try (var in = resource.getInputStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}
}
