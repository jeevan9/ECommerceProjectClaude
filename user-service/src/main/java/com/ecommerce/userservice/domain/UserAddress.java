package com.ecommerce.userservice.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "USER_ADDRESSES", schema = "USER_SERVICE",
    indexes = @Index(name = "IDX_USER_ADDRESSES_USER", columnList = "USER_ID"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "addressId")
public class UserAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "addr_seq")
    @SequenceGenerator(name = "addr_seq", sequenceName = "USER_SERVICE.USER_ADDRESSES_SEQ", allocationSize = 1)
    @Column(name = "ADDRESS_ID")
    private Long addressId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "USER_ID", nullable = false)
    private User user;

    @Column(name = "ADDRESS_TYPE", length = 20)
    @Builder.Default
    private String addressType = "HOME";

    @Column(name = "STREET", nullable = false, length = 255)
    private String street;

    @Column(name = "CITY", nullable = false, length = 100)
    private String city;

    @Column(name = "STATE", length = 100)
    private String state;

    @Column(name = "COUNTRY", nullable = false, length = 100)
    private String country;

    @Column(name = "ZIP_CODE", length = 20)
    private String zipCode;

    @Column(name = "IS_DEFAULT")
    @Builder.Default
    private boolean isDefault = false;

    @CreationTimestamp
    @Column(name = "CREATED_AT", updatable = false)
    private Instant createdAt;
}
