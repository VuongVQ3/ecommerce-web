package com.nutshop.site;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductHtmlTest {

	@Test
	void aWeightAlreadyInTheNameIsNotAddedAgain() {
		assertThat(PageMetaService.nameWithWeight("Hạnh nhân sấy", 500)).isEqualTo("Hạnh nhân sấy 500g");
		assertThat(PageMetaService.nameWithWeight("Mắc ca 500g", 500)).isEqualTo("Mắc ca 500g");
		assertThat(PageMetaService.nameWithWeight("Mắc ca 500 g", 500)).isEqualTo("Mắc ca 500 g");
		assertThat(PageMetaService.nameWithWeight("Hạt điều túi 1KG", 1000)).isEqualTo("Hạt điều túi 1KG");
		assertThat(PageMetaService.nameWithWeight("Granola 1,5 kg", 1500)).isEqualTo("Granola 1,5 kg");
		assertThat(PageMetaService.nameWithWeight("Óc chó 250gr", 250)).isEqualTo("Óc chó 250gr");
		// "5 gói" is a count, not a weight
		assertThat(PageMetaService.nameWithWeight("Combo 5 gói", 500)).isEqualTo("Combo 5 gói 500g");
		assertThat(PageMetaService.nameWithWeight("Hạt mix", null)).isEqualTo("Hạt mix");
	}

	@Test
	void descriptionIsReadLikeTheApp() {
		var html = new StringBuilder();
		ProductHtml.description(html, "Giới thiệu:\nHạt to,   béo.\n\n\nBảo quản\nNơi khô ráo.\nTránh nắng.\n\nGiao toàn quốc.");
		assertThat(html.toString()).isEqualTo("<div class=\"ssr-text\">"
				+ "<section><h2>Giới thiệu</h2><p>Hạt to, béo.</p></section>"
				+ "<section><h2>Bảo quản</h2><p>Nơi khô ráo.</p><p>Tránh nắng.</p></section>"
				+ "<section><p>Giao toàn quốc.</p></section></div>");

		html.setLength(0);
		ProductHtml.description(html, "Một dòng\nnối tiếp <b>đậm</b>");
		assertThat(html.toString()).isEqualTo("<div class=\"ssr-text\"><p>Một dòng nối tiếp &lt;b&gt;đậm&lt;/b&gt;</p></div>");

		html.setLength(0);
		ProductHtml.description(html, "  \n ");
		assertThat(html.toString()).isEmpty();
	}
}
