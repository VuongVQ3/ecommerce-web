package com.nutshop.product;

import jakarta.persistence.*;

@Entity
@Table(name = "categories")
// Public pages show it: changes empty their cache
@EntityListeners(com.nutshop.site.CatalogChangeListener.class)
public class Category {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false, unique = true)
	private String slug;

	protected Category() {
	}

	public Category(String name, String slug) {
		this.name = name;
		this.slug = slug;
	}

	public void rename(String name, String slug) {
		this.name = name;
		this.slug = slug;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getSlug() {
		return slug;
	}
}
