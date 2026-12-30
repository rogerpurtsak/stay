package com.stay.stays;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "stays")
public class Stay {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String locationName;

    private BigDecimal latitude;
    private BigDecimal longitude;
    private BigDecimal priceFrom;
    private BigDecimal rating;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String bookingUrl;
    private String vibeTags;

    /** Namespace of {@link #externalId}: see {@code com.stay.provider.StaySource}. */
    @Column(nullable = false)
    private String source;

    @Column(nullable = false)
    private String externalId;

    @Column(columnDefinition = "TEXT")
    private String address;

    private Integer starRating;
    private Integer reviewCount;
    private Instant contentUpdatedAt;
    private Instant detailsFetchedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "stay", fetch = FetchType.LAZY)
    @OrderBy("sortOrder ASC")
    private List<StayImage> images = new ArrayList<>();

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getLocationName() { return locationName; }
    public BigDecimal getLatitude() { return latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public BigDecimal getPriceFrom() { return priceFrom; }
    public BigDecimal getRating() { return rating; }
    public String getDescription() { return description; }
    public String getBookingUrl() { return bookingUrl; }
    public String getVibeTags() { return vibeTags; }
    public String getSource() { return source; }
    public String getExternalId() { return externalId; }
    public String getAddress() { return address; }
    public Integer getStarRating() { return starRating; }
    public Integer getReviewCount() { return reviewCount; }
    public Instant getContentUpdatedAt() { return contentUpdatedAt; }
    public Instant getDetailsFetchedAt() { return detailsFetchedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public List<StayImage> getImages() { return images; }
}
