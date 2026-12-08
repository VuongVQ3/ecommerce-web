package com.nutshop.site;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Server-rendered public pages (product, category, product list, blog) kept in memory for {@code app.public-pages.ttl}
 * (15 minutes; tests turn it off), so crawlers and link previews reading them at night do not wake the database (Neon
 * bills the hours its compute runs). An entry also expires when the price it shows stops being true (a running
 * promotion ends). Every change to the catalogue, promotions or the blog empties it once committed ({@link #evictAll},
 * CatalogChangeListener, SiteController.clearSitemapCache). The React app always loads live data, and carts and orders
 * always price from the database.
 */
@Component
public class PublicPageCache {
	/**
	 * What a page answered: HTML with a status (200 or 404), or a permanent redirect.
	 *
	 * @param validUntil when what it shows stops being true (null = only the TTL)
	 */
	public record Page(HttpStatus status, String html, String location, Instant validUntil) {

		public static Page html(HttpStatus status, String html, Instant validUntil) {
			return new Page(status, html, null, validUntil);
		}

		public static Page redirect(String location) {
			return new Page(HttpStatus.MOVED_PERMANENTLY, null, location, null);
		}
	}

	private final Clock clock;

	private final Duration ttl;

	private final Cache<String, Page> cache;

	public PublicPageCache(Clock clock, @Value("${app.public-pages.ttl:PT15M}") Duration ttl) {
		this.clock = clock;
		this.ttl = ttl;
		this.cache = Caffeine.newBuilder().maximumSize(1000).expireAfter(new Expiry<String, Page>() {
			@Override
			public long expireAfterCreate(String key, Page page, long currentTime) {
				return lifetime(page).toNanos();
			}

			@Override
			public long expireAfterUpdate(String key, Page page, long currentTime, long currentDuration) {
				return lifetime(page).toNanos();
			}

			@Override
			public long expireAfterRead(String key, Page page, long currentTime, long currentDuration) {
				return currentDuration;
			}
		}).build();
	}

	/** The cached answer for {@code key}, built (and kept) on a miss. */
	public ResponseEntity<String> get(String key, Supplier<Page> build, Function<Page, ResponseEntity<String>> render) {
		return render.apply(cache.get(key, k -> build.get()));
	}

	/** Empties the cache once the current transaction commits (at once outside a transaction). */
	public void evictAll() {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			cache.invalidateAll();
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				cache.invalidateAll();
			}
		});
	}

	long size() {
		cache.cleanUp();
		return cache.estimatedSize();
	}

	Duration lifetime(Page page) {
		if (page.validUntil() == null) {
			return ttl;
		}
		Duration left = Duration.between(clock.instant(), page.validUntil());
		return left.isNegative() ? Duration.ZERO : (left.compareTo(ttl) < 0 ? left : ttl);
	}
}
