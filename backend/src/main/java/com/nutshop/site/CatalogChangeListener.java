package com.nutshop.site;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import org.springframework.beans.factory.ObjectProvider;

/**
 * JPA listener on the entities the public pages show (Product, Category, ProductImage, ProductPromotion): any insert,
 * update or delete empties {@link PublicPageCache} once committed. Created by Spring (Hibernate's bean container), so
 * the cache is looked up lazily. Stock moves (native updates on orders) do not go through here: the cached pages show
 * no stock figure, and the app, carts and orders read stock live.
 */
public class CatalogChangeListener {

	private final ObjectProvider<PublicPageCache> cache;

	public CatalogChangeListener(ObjectProvider<PublicPageCache> cache) {
		this.cache = cache;
	}

	@PostPersist
	@PostUpdate
	@PostRemove
	void changed(Object entity) {
		PublicPageCache pages = cache.getIfAvailable();
		if (pages != null) {
			pages.evictAll();
		}
	}
}
