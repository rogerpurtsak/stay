package com.stay.provider.liteapi;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.List;

/**
 * Upstream LiteAPI v3 transfer objects (documented schema, tolerant parsing: unknown fields ignored,
 * single objects accepted where the docs show arrays). Kept package-private to the integration.
 */
final class LiteApiDtos {

    private LiteApiDtos() {}

    // ---- request ---------------------------------------------------------------------------------

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RatesRequest(
            String checkin,
            String checkout,
            String currency,
            String guestNationality,
            List<Occupancy> occupancies,
            BigDecimal latitude,
            BigDecimal longitude,
            Integer radius,
            List<String> hotelIds,
            Integer limit,
            Integer maxRatesPerHotel,
            Boolean roomMapping,
            Boolean includeHotelData,
            Integer timeout) {}

    record Occupancy(int adults) {}

    // ---- POST /hotels/rates response -----------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RatesResponse(List<HotelRates> data, List<HotelContent> hotels, Boolean sandbox, ErrorBody error) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HotelRates(String hotelId, List<RoomType> roomTypes) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomType(
            String offerId,
            @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) List<Money> offerRetailRate,
            List<Rate> rates) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Rate(
            Integer occupancyNumber,
            Integer maxOccupancy,
            Integer adultCount,
            String name,
            String boardName,
            JsonNode mappedRoomId,
            CancellationPolicies cancellationPolicies,
            RetailRate retailRate) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CancellationPolicies(String refundableTag) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RetailRate(
            @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) List<Money> total,
            @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) List<TaxFee> taxesAndFees) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Money(BigDecimal amount, String currency) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TaxFee(Boolean included, BigDecimal amount, String currency, String description) {}

    // ---- hotel content (rates.hotels[], GET /data/hotels data[], GET /data/hotel data) ---------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HotelContent(
            String id,
            String name,
            String hotelDescription,
            @JsonProperty("main_photo") String mainPhoto,
            String thumbnail,
            String address,
            String city,
            @JsonProperty("city_name") String cityName,
            String country,
            @JsonProperty("country_code") String countryCode,
            Double latitude,
            Double longitude,
            Location location,
            BigDecimal rating,
            BigDecimal stars,
            BigDecimal starRating,
            Integer reviewCount,
            @JsonProperty("review_count") Integer reviewCountSnake,
            List<HotelImage> hotelImages,
            List<RoomContent> rooms) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomContent(
            JsonNode id,
            String roomName,
            String description,
            Integer roomSizeSquare,
            String roomSizeUnit,
            Integer maxOccupancy,
            List<BedType> bedTypes,
            List<RoomPhoto> photos) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BedType(Integer quantity, String bedType) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoomPhoto(String url, @JsonProperty("hd_url") String hdUrl, Boolean mainPhoto) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Location(Double latitude, Double longitude) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HotelImage(String url, String urlHd, String caption, Integer order, Boolean defaultImage) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HotelListResponse(List<HotelContent> data, ErrorBody error) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record HotelDetailResponse(HotelContent data, ErrorBody error) {}

    /** Error envelope: {"error":{"code":2001,"message":"...","description":"..."}}. Match on code, not text. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(JsonNode code, String message, String description) {
        int codeAsInt() {
            if (code == null || code.isNull()) return -1;
            if (code.isNumber()) return code.asInt();
            try { return Integer.parseInt(code.asText().trim()); } catch (NumberFormatException e) { return -1; }
        }
    }
}
