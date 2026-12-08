package com.nutshop.site;

import com.nutshop.blog.BlogMarkdown;
import com.nutshop.product.ProductDtos.CategoryListing;
import com.nutshop.product.ProductDtos.ImageResponse;
import com.nutshop.product.ProductDtos.ProductDetail;
import com.nutshop.product.ProductDtos.ProductSummary;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Product pages and product lists as plain HTML inside #root (see HtmlPages), so crawlers that do not run JavaScript
 * read the name, price, description and the links to every product. React replaces it with ProductDetailPage /
 * ProductsPage, started from the same data (initial-data), so nothing jumps.
 * <p>
 * Every value is escaped here. Styled by the plain CSS rules for {@code .ssr-…} in frontend/src/index.css (Tailwind
 * only generates classes it finds in the frontend sources).
 */
final class ProductHtml {

	private ProductHtml() {
	}

	static String product(ProductDetail p) {
		var html = new StringBuilder("<main class=\"ssr-page ssr-product\">");
		html.append("<nav aria-label=\"Breadcrumb\"><a href=\"/\">Trang chủ</a> › <a href=\"/san-pham\">Sản phẩm</a> › ")
			.append("<a href=\"/danh-muc/").append(esc(p.category().slug())).append("\">").append(esc(p.category().name()))
			.append("</a></nav>");
		html.append("<article>");
		String image = primaryImage(p);
		if (image != null) {
			html.append("<img class=\"ssr-product-image\" src=\"").append(esc(BlogMarkdown.resized(image, 800)))
				.append("\" alt=\"").append(esc(p.name())).append("\"");
			ImageResponse first = p.images() == null || p.images().isEmpty() ? null : p.images().getFirst();
			if (first != null && first.width() != null && first.height() != null) {
				html.append(" width=\"").append(first.width()).append("\" height=\"").append(first.height()).append("\"");
			}
			html.append(" />");
		}
		html.append("<div><h1>").append(esc(p.name())).append("</h1>");
		html.append("<p class=\"ssr-price\">").append(price(p.price(), p.regularPrice(), p.discountPercent()))
			.append(" <span>/ ").append(esc(PageMetaService.weight(p.weightGrams()))).append("</span></p>");
		html.append("<dl class=\"ssr-facts\">");
		fact(html, "Khối lượng", PageMetaService.weight(p.weightGrams()));
		fact(html, "Xuất xứ", p.origin() == null || p.origin().isBlank() ? "Đang cập nhật" : p.origin());
		fact(html, "Hạn sử dụng", p.shelfLife());
		fact(html, "Thành phần", p.ingredients());
		fact(html, "Bảo quản", p.storageInstructions());
		html.append("</dl>");
		if (p.shortDescription() != null && !p.shortDescription().isBlank()) {
			html.append("<p class=\"ssr-lead\">").append(esc(p.shortDescription())).append("</p>");
		}
		description(html, p.description());
		html.append("</div></article></main>");
		return html.toString();
	}

	/**
	 * A category page (or every product for /san-pham): the heading and a link to each product, with its price.
	 *
	 * @param categories the storefront categories, linked as well so crawlers reach every category page
	 */
	static String list(String heading, String intro, List<ProductSummary> products, List<CategoryListing> categories) {
		var html = new StringBuilder("<main class=\"ssr-page ssr-list\">");
		html.append("<nav aria-label=\"Breadcrumb\"><a href=\"/\">Trang chủ</a> › <a href=\"/san-pham\">Sản phẩm</a></nav>");
		html.append("<h1>").append(esc(heading)).append("</h1>");
		if (intro != null) {
			html.append("<p class=\"ssr-lead\">").append(esc(intro)).append("</p>");
		}
		if (!categories.isEmpty()) {
			html.append("<nav aria-label=\"Danh mục sản phẩm\" class=\"ssr-chips\"><ul>");
			for (CategoryListing c : categories) {
				html.append("<li><a href=\"/danh-muc/").append(esc(c.slug())).append("\">").append(esc(c.name()))
					.append("</a></li>");
			}
			html.append("</ul></nav>");
		}
		if (products.isEmpty()) {
			html.append("<p>Danh mục chưa có sản phẩm. <a href=\"/san-pham\">Xem tất cả sản phẩm</a></p>");
		}
		else {
			html.append("<ul class=\"ssr-products\">");
			for (ProductSummary p : products) {
				html.append("<li><a href=\"/san-pham/").append(esc(p.slug())).append("\">").append(esc(p.name()))
					.append("</a> <span>").append(price(p.price(), p.regularPrice(), p.discountPercent()))
					.append(" / ").append(esc(PageMetaService.weight(p.weightGrams()))).append("</span>");
				if (p.shortDescription() != null && !p.shortDescription().isBlank()) {
					html.append("<p>").append(esc(p.shortDescription())).append("</p>");
				}
				html.append("</li>");
			}
			html.append("</ul>");
		}
		return html.append("</main>").toString();
	}

	private static String primaryImage(ProductDetail p) {
		if (p.images() != null && !p.images().isEmpty() && p.images().getFirst().url() != null) {
			return p.images().getFirst().url();
		}
		return p.imageUrl();
	}

	/** "189.000₫", or the sale price with the regular one struck out: "132.000₫ <s>189.000₫</s> -30%". */
	private static String price(Long price, Long regular, Integer discountPercent) {
		if (price == null) {
			return "";
		}
		var html = new StringBuilder("<strong>").append(esc(PageMetaService.price(price))).append("</strong>");
		if (regular != null && regular > price) {
			html.append(" <s><span class=\"sr-only\">Giá gốc </span>").append(esc(PageMetaService.price(regular)))
				.append("</s>");
			if (discountPercent != null) {
				html.append(" -").append(discountPercent).append('%');
			}
		}
		return html.toString();
	}

	private static void fact(StringBuilder html, String label, String value) {
		if (value == null || value.isBlank()) {
			return;
		}
		html.append("<dt>").append(esc(label)).append("</dt><dd>").append(esc(value)).append("</dd>");
	}

	/**
	 * Same reading as frontend/src/lib/description.ts: blocks separated by blank lines; a block of several lines
	 * starts with its title (a trailing colon dropped); a single block is one paragraph.
	 */
	static void description(StringBuilder html, String text) {
		List<List<String>> blocks = new ArrayList<>();
		blocks.add(new ArrayList<>());
		for (String raw : (text == null ? "" : text).split("\\r\\n?|\\n", -1)) {
			String line = raw.replaceAll("\\s+", " ").trim();
			if (!line.isEmpty()) {
				blocks.getLast().add(line);
			}
			else if (!blocks.getLast().isEmpty()) {
				blocks.add(new ArrayList<>());
			}
		}
		List<List<String>> sections = blocks.stream().filter(b -> !b.isEmpty()).toList();
		if (sections.isEmpty()) {
			return;
		}
		html.append("<div class=\"ssr-text\">");
		if (sections.size() == 1) {
			html.append("<p>").append(esc(String.join(" ", sections.getFirst()))).append("</p>");
		}
		else {
			for (List<String> block : sections) {
				html.append("<section>");
				List<String> lines = block;
				if (block.size() > 1) {
					String title = block.getFirst().replaceAll("\\s*[:：]+$", "");
					if (!title.isEmpty()) {
						html.append("<h2>").append(esc(title)).append("</h2>");
					}
					lines = block.subList(1, block.size());
				}
				for (String line : lines) {
					html.append("<p>").append(esc(line)).append("</p>");
				}
				html.append("</section>");
			}
		}
		html.append("</div>");
	}

	private static String esc(String value) {
		return HtmlUtils.htmlEscape(value == null ? "" : value, "UTF-8");
	}
}
