package com.ecommerce.productservice.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "CATEGORIES", schema = "PRODUCT_SERVICE")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@EqualsAndHashCode(of = "categoryId")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "categories_seq")
    @SequenceGenerator(name = "categories_seq", sequenceName = "PRODUCT_SERVICE.CATEGORIES_SEQ", allocationSize = 10)
    @Column(name = "CATEGORY_ID")
    private Long categoryId;

    @Column(name = "NAME", nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "SLUG", nullable = false, unique = true, length = 100)
    private String slug;

    @Column(name = "DESCRIPTION", length = 500)
    private String description;

    @JsonIgnore  // Prevent serialization of self-referencing lazy proxy
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "PARENT_ID")
    private Category parent;

    @JsonIgnore  // Prevent serialization of uninitialized lazy collection
    @OneToMany(mappedBy = "parent")
    @Builder.Default
    private List<Category> subcategories = new ArrayList<>();

    @Column(name = "IS_ACTIVE")
    @Builder.Default
    private boolean active = true;
}
