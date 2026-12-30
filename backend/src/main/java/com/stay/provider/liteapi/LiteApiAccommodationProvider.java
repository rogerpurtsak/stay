package com.stay.provider.liteapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.common.StayApiException;
import com.stay.provider.*;
import com.stay.provider.liteapi.LiteApiDtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.*;

/**
 * LiteAPI v3 sandbox provider. One {@code POST /hotels/rates} (coordinates + radius + dates + party,
 * {@code includeHotelData}) returns hotel metadata in {@code hotels[]} and prices in {@code data[]};
 * they are joined on the hotel id. If the combined metadata is missing, metadata is fetched with a bounded
 * {@code GET /data/hotels?hotelIds=...}; hotels still unresolved get at most a few {@code GET /data/hotel} lookups.
 * Hotels that cannot be resolved with real data are skipped, never fabricated.
 */
public class LiteApiAccommodationProvider implements AccommodationProvider {

    private static final Logger log = LoggerFactory.getLogger(LiteApiAccommodationProvider.class);

    private final LiteApiClient client;
    private final LiteApiProperties props;
    private final Clock clock;

    public LiteApiAccommodationProvider(LiteApiClient client, LiteApiProperties props, Clock clock) {
        this.client = client;
        this.props = props;
        this.clock = clock;
    }

    public static LiteApiAccommodationProvider create(LiteApiProperties props, ObjectMapper mapper, Clock clock) {
        HttpClient jdk = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.connectTimeoutMs()))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(Duration.ofMillis(props.readTimeoutMs()));
        RestClient http = RestClient.builder().requestFactory(factory).build();
        LiteApiClient client = new LiteApiClient(http, mapper, props, Thread::sleep, System::nanoTime);
        return new LiteApiAccommodationProvider(client, props, clock);
    }

    @Override
    public StaySource source() {
        return StaySource.LITEAPI_SANDBOX;
    }

    @Override
    public SearchResult search(TripSearchCriteria c) {
        validate(c);
        String corr = UUID.randomUUID().toString().substring(0, 8);
        long t0 = System.nanoTime();

        RatesRequest req = new RatesRequest(
                c.checkin().toString(), c.checkout().toString(), c.currency(), c.guestNationality(),
                List.of(new Occupancy(c.adults())),
                c.latitude(), c.longitude(), c.radiusMeters(), null,
                // roomMapping=true adds mappedRoomId, which links the priced offer to the hotel's room photos/beds
                c.limit(), 1, true, true, props.upstreamTimeoutSeconds());

        RatesResponse res = client.searchRates(req, corr);
        if (res == null || res.data() == null || res.data().isEmpty()) {
            log.info("event=provider_search corr={} source=LITEAPI_SANDBOX offers=0 listings=0 latencyMs={}",
                    corr, (System.nanoTime() - t0) / 1_000_000);
            return new SearchResult(StaySource.LITEAPI_SANDBOX, List.of(), clock.instant());
        }

        Map<String, HotelContent> content = new HashMap<>();
        boolean combinedMetadata = res.hotels() != null;
        if (combinedMetadata) {
            for (HotelContent h : res.hotels()) {
                if (h != null && LiteApiMapper.isValidId(h.id())) content.putIfAbsent(h.id(), h);
            }
        }

        // Deduplicate on hotel id, skipping invalid identities.
        Map<String, HotelRates> byId = new LinkedHashMap<>();
        for (HotelRates hr : res.data()) {
            if (hr != null && LiteApiMapper.isValidId(hr.hotelId())) byId.putIfAbsent(hr.hotelId(), hr);
        }

        int fallbackCalls = 0;
        if (!combinedMetadata && !byId.isEmpty()) {
            // Documented fallback: bounded metadata request for exactly the hotels we have prices for.
            List<String> ids = byId.keySet().stream().limit(c.limit()).toList();
            for (HotelContent h : client.listHotels(ids, c.limit(), corr)) {
                if (h != null && LiteApiMapper.isValidId(h.id())) content.putIfAbsent(h.id(), h);
            }
            fallbackCalls++;
        }

        List<ProviderListing> listings = new ArrayList<>();
        int detailLookups = 0;
        int noOffer = 0, noContent = 0, outside = 0;
        for (HotelRates hr : byId.values()) {
            if (listings.size() >= c.limit()) break;
            Optional<ProviderQuote> quote = LiteApiMapper.cheapestOffer(hr, c);
            if (quote.isEmpty()) { noOffer++; continue; }

            HotelContent h = content.get(hr.hotelId());
            if (h == null && detailLookups < props.maxDetailLookups()) {
                detailLookups++;
                h = client.hotelDetail(hr.hotelId(), corr).orElse(null);
            }
            ProviderProperty property = LiteApiMapper.toProperty(h, props.maxImages());
            if (property == null || !property.externalId().equals(hr.hotelId())) { noContent++; continue; }

            double meters = LiteApiMapper.haversineMeters(c.latitude(), c.longitude(),
                    property.latitude(), property.longitude());
            if (meters > c.radiusMeters() * 1.02) { outside++; continue; }

            listings.add(new ProviderListing(property, quote.get()));
        }

        log.info("event=provider_search corr={} source=LITEAPI_SANDBOX hotelsInResponse={} listings={} "
                        + "skippedNoOffer={} skippedNoContent={} skippedOutsideRadius={} fallbackCalls={} detailLookups={} latencyMs={}",
                corr, byId.size(), listings.size(), noOffer, noContent, outside, fallbackCalls, detailLookups,
                (System.nanoTime() - t0) / 1_000_000);
        return new SearchResult(StaySource.LITEAPI_SANDBOX, List.copyOf(listings), clock.instant());
    }

    @Override
    public Optional<ProviderProperty> fetchDetails(String externalId) {
        if (!LiteApiMapper.isValidId(externalId)) return Optional.empty();
        String corr = UUID.randomUUID().toString().substring(0, 8);
        return client.hotelDetail(externalId, corr)
                .map(h -> LiteApiMapper.toProperty(h, props.maxImages()))
                .filter(p -> p.externalId().equals(externalId));
    }

    private void validate(TripSearchCriteria c) {
        if (c.latitude() == null || c.longitude() == null) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_LOCATION_MISSING",
                    "This trip has no map location. Create a new trip and pick a destination from the search.");
        }
        if (c.radiusMeters() < 1000) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_INVALID", "Search radius is too small");
        }
        if (c.adults() < 1 || c.nights() < 1) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_INVALID", "Trip dates or guests are invalid");
        }
        if (c.checkin().isBefore(java.time.LocalDate.now(clock))) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TRIP_DATES_PAST",
                    "This trip's dates are in the past. Create a new trip with future dates.");
        }
    }
}
