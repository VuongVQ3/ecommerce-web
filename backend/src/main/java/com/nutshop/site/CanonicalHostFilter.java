package com.nutshop.site;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;

/**
 * The same site answers at Render's own address (hat-lanh.onrender.com) and at the shop's domain: requests to
 * {@code *.onrender.com} move permanently to {@code SITE_URL} with the same path and query, so search engines see one
 * site (the pages already carry a canonical link to it). GET and HEAD get a 301; other methods a 308, which keeps the
 * method and body. {@code /api/health} is left alone: Render's health check and the uptime monitor may call it there.
 * Off when SITE_URL itself is an onrender.com address (nothing better to send people to).
 * <p>
 * Runs right after Spring's ForwardedHeaderFilter, before security, rate limits and everything else.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CanonicalHostFilter extends OncePerRequestFilter {

	static final String RENDER_SUFFIX = ".onrender.com";

	private final String target;

	public CanonicalHostFilter(SiteProperties site) {
		String base = site.url() == null ? "" : site.url().replaceAll("/+$", "");
		String host = host(base);
		this.target = host == null || isRender(host) ? null : base;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return target == null || "/api/health".equals(request.getRequestURI())
				|| !(isRender(request.getServerName()) || isRender(request.getHeader(HttpHeaders.HOST)));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String query = request.getQueryString();
		String location = target + request.getRequestURI() + (query == null || query.isEmpty() ? "" : "?" + query);
		boolean safe = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
		response.setStatus(safe ? HttpServletResponse.SC_MOVED_PERMANENTLY : 308);
		response.setHeader(HttpHeaders.LOCATION, location);
	}

	/** "hat-lanh.onrender.com", also with a port or in capitals. */
	static boolean isRender(String host) {
		if (host == null) {
			return false;
		}
		String name = host.trim().toLowerCase(Locale.ROOT);
		int colon = name.lastIndexOf(':');
		if (colon > 0 && name.indexOf(']') < colon) {
			name = name.substring(0, colon);
		}
		return name.endsWith(RENDER_SUFFIX);
	}

	private static String host(String url) {
		try {
			return URI.create(url).getHost();
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
