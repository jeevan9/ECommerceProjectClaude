package com.ecommerce.productservice.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "PRODUCT_IMAGES", schema = "PRODUCT_SERVICE")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProductImage {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "product_images_seq")
    @SequenceGenerator(name = "product_images_seq", sequenceName = "PRODUCT_SERVICE.PRODUCT_IMAGES_SEQ", allocationSize = 10)
    @Column(name = "IMAGE_ID")
    private Long imageId;

    @JsonIgnore   // Prevent Jackson from serializing the Hibernate lazy proxy back to Product
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "PRODUCT_ID", nullable = false)
    private Product product;

    @Column(name = "IMAGE_URL", nullable = false, length = 500)
    private String imageUrl;

    @Column(name = "ALT_TEXT", length = 255)
    private String altText;

    @Column(name = "DISPLAY_ORDER")
    @Builder.Default
    private Integer displayOrder = 0;

    @Column(name = "IS_PRIMARY")
    @Builder.Default
    private boolean primary = false;
}
