package com.nutshop.site;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** The uptime monitor pings /api/health every few minutes: it must never wake the database. */
class HealthCheckTest {

	@Test
	void answersOkWithoutTouchingTheDatabase() {
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		var controller = new SiteController(null, null, jdbc, Clock.systemUTC(), new PublicPageCache(Clock.systemUTC(), java.time.Duration.ofMinutes(15)));
		var response = controller.health();
		assertThat(response.getStatusCode().value()).isEqualTo(200);
		assertThat(response.getBody()).isEqualTo("ok");
		verifyNoInteractions(jdbc);
	}
}
