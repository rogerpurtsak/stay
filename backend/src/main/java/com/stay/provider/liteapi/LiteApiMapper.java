package com.stay.provider.liteapi;

import com.stay.provider.ProviderProperty;
import com.stay.provider.ProviderRoom;
import com.stay.provider.ProviderQuote;
import com.stay.provider.ProviderQuote.TaxStatus;
import com.stay.provider.TripSearchCriteria;
import com.stay.provider.liteapi.LiteApiDtos.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;

/** Pure mapping from upstream DTOs to provider-neutral types. Never invents data: absent stays null. */
final class LiteApiMapper {

    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_.-]{1,100}");
    private static final Pattern TAGS = Pattern.compile("<[^>]*>");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final int MAX_DESCRIPTION = 1500;
    /** Guest rating scale observed in real sandbox responses (e.g. 8.5, 9.4): 0-10. Anything outside is unknown. */
    private static final BigDecimal MAX_RATING = BigDecimal.TEN;

    private LiteApiMapper() {}

    static boolean isValidId(String id) {
        return id != null && VALID_ID.matcher(id).matches();
    }

    // ---- content -------------------------------------------------------------------------------------

    static ProviderProperty toProperty(HotelContent h, int maxImages) {
        if (h == null || !isValidId(h.id()) || h.name() == null || h.name().isBlank()) return null;

        BigDecimal lat = coord(first(h.latitude(), h.location() == null ? null : h.location().latitude()), 90);
        BigDecimal lon = coord(first(h.longitude(), h.location() == null ? null : h.location().longitude()), 180);
        // A property without usable coordinates cannot be checked against the radius: reject it.
        if (lat == null || lon == null) return null;

        String city = firstNonBlank(h.city(), h.cityName());
        String country = countryName(firstNonBlank(h.country(), h.countryCode()));
        String address = blankToNull(h.address());
        String locationName = joinNonBlank(", ", city, country);
        if (locationName.isEmpty() && address != null) locationName = address;

        Integer reviews = first(h.reviewCount(), h.reviewCountSnake());
        BigDecimal stars = first(h.starRating(), h.stars());

        return new ProviderProperty(
                h.id().trim(),
                h.name().trim(),
                locationName,
                address,
                lat, lon,
                cleanDescription(h.hotelDescription()),
                rating(h.rating()),
                reviews != null && reviews >= 0 ? reviews : null,
                stars != null && stars.signum() > 0 && stars.compareTo(BigDecimal.TEN) <= 0
                        ? stars.setScale(0, RoundingMode.HALF_UP).intValue() : null,
                images(h, maxImages),
                rooms(h));
    }

    /** Guest rating out of 10 (distinct from the hotel's star class); null when absent or out of range. */
    static BigDecimal rating(BigDecimal raw) {
        if (raw == null || raw.signum() <= 0 || raw.compareTo(MAX_RATING) > 0) return null;
        return raw.setScale(1, RoundingMode.HALF_UP);
    }

    /** Room types with their own photos and beds (detail lookups only). Rooms without an id are dropped. */
    static List<ProviderRoom> rooms(HotelContent h) {
        if (h.rooms() == null) return List.of();
        List<ProviderRoom> out = new ArrayList<>();
        for (RoomContent r : h.rooms()) {
            String id = r == null ? null : idOf(r.id());
            if (id == null || r.roomName() == null || r.roomName().isBlank()) continue;
            LinkedHashSet<String> photos = new LinkedHashSet<>();
            if (r.photos() != null) {
                r.photos().stream().filter(Objects::nonNull)
                        .sorted(Comparator.comparing((RoomPhoto p) -> !Boolean.TRUE.equals(p.mainPhoto())))
                        .forEach(p -> addHttps(photos, firstNonBlank(p.hdUrl(), p.url())));
            }
            List<String> beds = new ArrayList<>();
            if (r.bedTypes() != null) {
                for (BedType b : r.bedTypes()) {
                    if (b != null && b.bedType() != null && !b.bedType().isBlank()) {
                        beds.add(b.quantity() != null && b.quantity() > 1 ? b.quantity() + " × " + b.bedType() : b.bedType());
                    }
                }
            }
            Integer size = r.roomSizeSquare() != null && r.roomSizeSquare() > 0
                    && (r.roomSizeUnit() == null || "sqm".equalsIgnoreCase(r.roomSizeUnit())) ? r.roomSizeSquare() : null;
            out.add(new ProviderRoom(id, r.roomName().trim(), cleanDescription(r.description()), size,
                    r.maxOccupancy(), List.copyOf(beds), photos.stream().limit(6).toList()));
        }
        return List.copyOf(out);
    }

    /** Ids arrive as numbers in both rates (mappedRoomId) and content (id); compare them as text. */
    static String idOf(com.fasterxml.jackson.databind.JsonNode n) {
        if (n == null || n.isNull()) return null;
        String s = n.asText("").trim();
        return s.isEmpty() || "0".equals(s) ? null : s;
    }

    private static final Pattern FACADE = Pattern.compile("building|exterior|facade|façade|outside", Pattern.CASE_INSENSITIVE);

    static List<String> images(HotelContent h, int max) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        if (h.hotelImages() != null) {
            h.hotelImages().stream()
                    .filter(Objects::nonNull)
                    .sorted(Comparator
                            // facade shots last: a building photo tells a guest little about where they will sleep
                            .comparing((HotelImage i) -> i.caption() != null && FACADE.matcher(i.caption()).find())
                            .thenComparing((HotelImage i) -> !Boolean.TRUE.equals(i.defaultImage()))
                            .thenComparing(i -> i.order() == null ? Integer.MAX_VALUE : i.order()))
                    .forEach(i -> addHttps(urls, firstNonBlank(i.urlHd(), i.url())));
        }
        addHttps(urls, h.mainPhoto());
        addHttps(urls, h.thumbnail());
        return urls.stream().limit(Math.max(1, max)).toList();
    }

    private static void addHttps(Set<String> sink, String url) {
        if (url != null) {
            String u = url.trim();
            if (u.regionMatches(true, 0, "https://", 0, 8) && u.length() < 2000) sink.add(u);
        }
    }

    static String cleanDescription(String html) {
        if (html == null) return null;
        String text = TAGS.matcher(html).replaceAll(" ")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
        text = SPACES.matcher(text).replaceAll(" ").trim();
        if (text.isEmpty()) return null;
        if (text.length() > MAX_DESCRIPTION) {
            int cut = text.lastIndexOf(' ', MAX_DESCRIPTION);
            text = text.substring(0, cut > 600 ? cut : MAX_DESCRIPTION) + "…";
        }
        return text;
    }

    /** DB columns are NUMERIC(9,6); also rejects NaN/out-of-range. */
    static BigDecimal coord(Double v, int bound) {
        if (v == null || v.isNaN() || v.isInfinite() || Math.abs(v) > bound) return null;
        return BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }

    static double haversineMeters(BigDecimal lat1, BigDecimal lon1, BigDecimal lat2, BigDecimal lon2) {
        double r = 6_371_000;
        double dLat = Math.toRadians(lat2.doubleValue() - lat1.doubleValue());
        double dLon = Math.toRadians(lon2.doubleValue() - lon1.doubleValue());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1.doubleValue())) * Math.cos(Math.toRadians(lat2.doubleValue()))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    // ---- pricing ---------------------------------------------------------------------------------------

    /**
     * Cheapest valid, complete offer for the whole party. Uses {@code offerRetailRate} (the whole offer) and
     * falls back to the single room's {@code retailRate.total}. Alternative offers are never summed.
     * Amounts must be positive and in the requested currency.
     */
    static Optional<ProviderQuote> cheapestOffer(HotelRates hotel, TripSearchCriteria c) {
        if (hotel == null || hotel.roomTypes() == null) return Optional.empty();
        int nights = c.nights();
        if (nights < 1) return Optional.empty();

        ProviderQuote best = null;
        for (RoomType rt : hotel.roomTypes()) {
            ProviderQuote q = toQuote(rt, c, nights);
            if (q != null && (best == null || q.total().compareTo(best.total()) < 0)) best = q;
        }
        return Optional.ofNullable(best);
    }

    private static ProviderQuote toQuote(RoomType rt, TripSearchCriteria c, int nights) {
        if (rt == null || rt.offerId() == null || rt.offerId().isBlank()) return null; // not a bookable offer
        // MVP: exactly one room for the whole party
        if (rt.rates() == null || rt.rates().size() != 1 || rt.rates().get(0) == null) return null;
        Rate rate = rt.rates().get(0);
        if (rate.maxOccupancy() != null && rate.maxOccupancy() < c.adults()) return null;

        BigDecimal total = amountIn(rt.offerRetailRate(), c.currency());
        if (total == null && rate.retailRate() != null) total = amountIn(rate.retailRate().total(), c.currency());
        if (total == null) return null;

        TaxStatus status = TaxStatus.UNKNOWN;
        BigDecimal extra = null;
        List<TaxFee> fees = rate.retailRate() == null ? null : rate.retailRate().taxesAndFees();
        if (fees != null && !fees.isEmpty()) {
            status = TaxStatus.INCLUDED;
            BigDecimal sum = BigDecimal.ZERO;
            boolean comparable = true;
            for (TaxFee f : fees) {
                if (f == null || !Boolean.FALSE.equals(f.included())) continue;
                if (f.amount() == null || f.amount().signum() <= 0) continue;
                status = TaxStatus.EXTRA_DUE_AT_PROPERTY;
                if (f.currency() != null && f.currency().equalsIgnoreCase(c.currency())) {
                    sum = sum.add(f.amount());
                } else {
                    comparable = false;
                }
            }
            if (status == TaxStatus.EXTRA_DUE_AT_PROPERTY && comparable && sum.signum() > 0) {
                extra = sum.setScale(2, RoundingMode.HALF_UP);
            }
        }

        BigDecimal rounded = total.setScale(2, RoundingMode.HALF_UP);
        BigDecimal nightly = rounded.divide(BigDecimal.valueOf(nights), 2, RoundingMode.HALF_UP);
        Boolean refundable = rate.cancellationPolicies() == null ? null
                : "RFN".equalsIgnoreCase(rate.cancellationPolicies().refundableTag()) ? Boolean.TRUE
                : "NRFN".equalsIgnoreCase(rate.cancellationPolicies().refundableTag()) ? Boolean.FALSE : null;
        ProviderQuote.RoomOffer room = new ProviderQuote.RoomOffer(idOf(rate.mappedRoomId()),
                blankToNull(rate.name()), blankToNull(rate.boardName()), refundable);
        return new ProviderQuote(rounded, c.currency().toUpperCase(Locale.ROOT), nightly, nights, status, extra, room);
    }

    /** First positive amount whose currency equals the requested one; null if none (never converts). */
    static BigDecimal amountIn(List<Money> monies, String currency) {
        if (monies == null) return null;
        for (Money m : monies) {
            if (m != null && m.amount() != null && m.amount().signum() > 0
                    && m.currency() != null && m.currency().equalsIgnoreCase(currency)) {
                return m.amount();
            }
        }
        return null;
    }

    // ---- small helpers ----------------------------------------------------------------------------------

    private static String countryName(String code) {
        if (code == null || code.isBlank()) return null;
        String c = code.trim();
        if (c.length() == 2) {
            String name = new Locale("", c.toUpperCase(Locale.ROOT)).getDisplayCountry(Locale.ENGLISH);
            return name.isBlank() ? null : name;
        }
        return c; // upstream sometimes sends a country name; use as given
    }

    @SafeVarargs
    private static <T> T first(T... values) {
        for (T v : values) if (v != null) return v;
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String joinNonBlank(String sep, String... parts) {
        StringJoiner j = new StringJoiner(sep);
        for (String p : parts) if (p != null && !p.isBlank()) j.add(p);
        return j.toString();
    }
}
