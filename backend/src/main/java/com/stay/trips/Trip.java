package com.stay.trips;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Only changed columns are written, so a filter change and an edit by different members never overwrite each other. */
@Entity
@DynamicUpdate
@Table(name = "trips")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID createdByUserId;

    @Column(unique = true, nullable = false)
    private String inviteCode;

    @Column(nullable = false)
    private String locationName;

    private BigDecimal latitude;
    private BigDecimal longitude;

    @Column(nullable = false)
    private int radiusKm = 25;

    @Column(nullable = false)
    private int guests = 1;

    private String vibe;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    private Instant deletedAt;

    /** Budget range per person per night in the display currency (null = no bound). */
    @Column(name = "filter_min_price_per_person")
    private BigDecimal filterMinPricePerPerson;

    @Column(name = "filter_max_price_per_person")
    private BigDecimal filterMaxPricePerPerson;

    @Column(name = "filter_min_stars")
    private Integer filterMinStars;

    @Column(name = "filter_sort", nullable = false)
    private String filterSort = "RECOMMENDED";

    /** Written only with SQL (see TripService / CandidateStore), never by the entity. */
    @Column(name = "deck_version", insertable = false, updatable = false)
    private int deckVersion;

    @Column(name = "deck_searched_version", insertable = false, updatable = false)
    private int deckSearchedVersion;

    public UUID getId() { return id; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(UUID createdByUserId) { this.createdByUserId = createdByUserId; }
    public String getInviteCode() { return inviteCode; }
    public void setInviteCode(String inviteCode) { this.inviteCode = inviteCode; }
    public String getLocationName() { return locationName; }
    public void setLocationName(String locationName) { this.locationName = locationName; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public int getRadiusKm() { return radiusKm; }
    public void setRadiusKm(int radiusKm) { this.radiusKm = radiusKm; }
    public int getGuests() { return guests; }
    public void setGuests(int guests) { this.guests = guests; }
    public String getVibe() { return vibe; }
    public void setVibe(String vibe) { this.vibe = vibe; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
    public boolean isDeleted() { return deletedAt != null; }
    public BigDecimal getFilterMinPricePerPerson() { return filterMinPricePerPerson; }
    public void setFilterMinPricePerPerson(BigDecimal v) { this.filterMinPricePerPerson = v; }
    public BigDecimal getFilterMaxPricePerPerson() { return filterMaxPricePerPerson; }
    public void setFilterMaxPricePerPerson(BigDecimal v) { this.filterMaxPricePerPerson = v; }
    public Integer getFilterMinStars() { return filterMinStars; }
    public void setFilterMinStars(Integer v) { this.filterMinStars = v; }
    public String getFilterSort() { return filterSort; }
    public void setFilterSort(String v) { this.filterSort = v; }
    public int getDeckVersion() { return deckVersion; }
    public int getDeckSearchedVersion() { return deckSearchedVersion; }
}
