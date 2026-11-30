package com.nutshop.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** The auto-cancel timer exists only when switched on; off, nothing is scheduled and the database is never asked. */
class PendingOrderExpiryJobTest {

	private final OrderService orders = mock(OrderService.class);

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withBean(OrderService.class, () -> orders)
		.withUserConfiguration(PendingOrderExpiryJob.class);

	@Test
	void offWithTheShippedSettings() {
		// application.properties as deployed (APP_ORDERS_EXPIRY_SWEEP_ENABLED not set)
		runner.withInitializer(new ConfigDataApplicationContextInitializer()).run(context -> {
			assertThat(context).doesNotHaveBean(PendingOrderExpiryJob.class);
			assertThat(context.getEnvironment().getProperty("app.orders.expiry-sweep-enabled")).isEqualTo("false");
			// If it is switched on again: 7 days before an unconfirmed order is cancelled
			assertThat(Duration.parse(context.getEnvironment().getProperty("app.orders.pending-expiry"))).isEqualTo(Duration.ofDays(7));
			assertThat(context.getEnvironment().getProperty("app.orders.max-open-pending-per-phone")).isEqualTo("10");
			// And no connection kept open to Neon while the site is idle
			assertThat(context.getEnvironment().getProperty("spring.datasource.hikari.minimum-idle")).isEqualTo("0");
			assertThat(context.getEnvironment().getProperty("spring.datasource.hikari.idle-timeout")).isEqualTo("60000");
			assertThat(context.getEnvironment().getProperty("spring.datasource.hikari.keepalive-time")).isEqualTo("0");
		});
	}

	@Test
	void offWhenNotSetOrFalse() {
		runner.run(context -> assertThat(context).doesNotHaveBean(PendingOrderExpiryJob.class));
		runner.withPropertyValues("app.orders.expiry-sweep-enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean(PendingOrderExpiryJob.class));
	}

	@Test
	void onRunsTheSweep() {
		runner.withPropertyValues("app.orders.expiry-sweep-enabled=true").run(context -> {
			assertThat(context).hasSingleBean(PendingOrderExpiryJob.class);
			context.getBean(PendingOrderExpiryJob.class).run();
			verify(orders).expireStalePendingOrders();
		});
	}
}
