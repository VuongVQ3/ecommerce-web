package com.nutshop.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs {@link OrderService#expireStalePendingOrders()} every {@code app.orders.expiry-sweep-ms}, only when
 * {@code app.orders.expiry-sweep-enabled=true} (env {@code APP_ORDERS_EXPIRY_SWEEP_ENABLED}). Off by default: the bean is
 * not created at all, so nothing wakes the database on a timer (Neon's free plan bills the hours its compute runs) and
 * the shop confirms or cancels PENDING orders by hand. The sweep itself stays in OrderService, tested and ready.
 */
@Component
@ConditionalOnProperty(name = "app.orders.expiry-sweep-enabled", havingValue = "true")
public class PendingOrderExpiryJob {

	private final OrderService orders;

	public PendingOrderExpiryJob(OrderService orders) {
		this.orders = orders;
	}

	@Scheduled(fixedDelayString = "${app.orders.expiry-sweep-ms}")
	public void run() {
		orders.expireStalePendingOrders();
	}
}
