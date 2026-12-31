package com.stay.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Loopback stand-in for LiteAPI used by integration tests (the app only sends its key to loopback when
 * LITEAPI_BASE_URL is overridden). Responses are synthetic and generated per request.
 */
final class LiteApiStubServer {

    private static final ObjectMapper M = new ObjectMapper();

    record Hotel(String id, String name, double lat, double lon, double nightly, int stars) {
        Hotel(String id, String name, double lat, double lon, double nightly) {
            this(id, name, lat, lon, nightly, 0);
        }
    }

    final HttpServer server;
    final int port;
    final List<String> requests = new CopyOnWriteArrayList<>();       // "METHOD path"
    final List<JsonNode> rateBodies = new CopyOnWriteArrayList<>();
    final AtomicInteger rateCalls = new AtomicInteger();
    volatile int forcedStatus = 0;                                      // e.g. 401 for every request
    volatile boolean noAvailability = false;
    volatile List<Hotel> hotels = List.of();
    volatile long delayMs = 0;
    volatile Function<JsonNode, Double> priceFactor = body -> 1.0;      // lets tests make price depend on the dates
    final Set<String> seenKeys = Collections.synchronizedSet(new HashSet<>());

    LiteApiStubServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        port = server.getAddress().getPort();
        server.createContext("/v3.0", this::handle);
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + port + "/v3.0";
    }

    void reset() {
        requests.clear();
        rateBodies.clear();
        rateCalls.set(0);
        forcedStatus = 0;
        noAvailability = false;
        delayMs = 0;
        priceFactor = body -> 1.0;
        hotels = List.of();
    }

    private void handle(HttpExchange ex) throws IOException {
        String key = ex.getRequestHeaders().getFirst("X-API-Key");
        if (key != null) seenKeys.add(key);
        String path = ex.getRequestURI().getPath();
        requests.add(ex.getRequestMethod() + " " + path);
        byte[] in = ex.getRequestBody().readAllBytes();
        try {
            if (delayMs > 0) Thread.sleep(delayMs);
        } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }

        if (forcedStatus != 0) {
            respond(ex, forcedStatus, "{\"error\":{\"code\":" + forcedStatus + ",\"message\":\"stub\"}}");
            return;
        }
        if (path.endsWith("/hotels/rates")) {
            rateCalls.incrementAndGet();
            JsonNode body = M.readTree(in);
            rateBodies.add(body);
            if (noAvailability) {
                respond(ex, 200, "{\"error\":{\"code\":2001,\"message\":\"no availability found\"}}");
                return;
            }
            respond(ex, 200, ratesJson(body));
        } else if (path.endsWith("/data/hotel")) {
            String q = ex.getRequestURI().getQuery() == null ? "" : ex.getRequestURI().getQuery();
            String id = q.replaceAll(".*hotelId=([^&]*).*", "$1");
            // a hotel's own star class when the test set one; -1 = unknown everywhere; default 4
            int stars = hotels.stream().filter(h -> h.id().equals(id)).mapToInt(Hotel::stars).findFirst().orElse(0);
            String starJson = stars < 0 ? "" : "\"starRating\":" + (stars > 0 ? stars : 4) + ",";
            respond(ex, 200, "{\"data\":{\"id\":\"" + id + "\",\"name\":\"Detailed " + id + "\","
                    + "\"hotelDescription\":\"<p>Rich <b>description</b> for " + id + "</p>\","
                    + "\"hotelImages\":[{\"url\":\"https://img.example/" + id + "/1.jpg\",\"order\":1,\"defaultImage\":true},"
                    + "{\"url\":\"https://img.example/" + id + "/2.jpg\",\"order\":2},{\"url\":\"https://img.example/" + id + "/3.jpg\",\"order\":3}],"
                    + "\"rooms\":[{\"id\":999,\"roomName\":\"Other Room\",\"photos\":[{\"url\":\"https://img.example/" + id + "/other.jpg\"}]},"
                    + "{\"id\":555,\"roomName\":\"Double Room\",\"description\":\"<p>Bright double room.</p>\",\"roomSizeSquare\":22,\"roomSizeUnit\":\"sqm\",\"maxOccupancy\":2,"
                    + "\"bedTypes\":[{\"quantity\":2,\"bedType\":\"Twin bed\"}],"
                    + "\"photos\":[{\"url\":\"https://img.example/" + id + "/room-a.jpg\",\"mainPhoto\":true},{\"url\":\"https://img.example/" + id + "/room-b.jpg\"}]}],"
                    + "\"address\":\"1 Detail Street\"," + starJson + "\"rating\":8.6,\"reviewCount\":77,"
                    + "\"location\":{\"latitude\":28.09,\"longitude\":-16.73}}}");
        } else {
            respond(ex, 404, "{\"error\":{\"code\":404,\"message\":\"stub: unexpected endpoint\"}}");
        }
    }

    private String ratesJson(JsonNode body) throws IOException {
        long nights = java.time.temporal.ChronoUnit.DAYS.between(
                java.time.LocalDate.parse(body.get("checkin").asText()), java.time.LocalDate.parse(body.get("checkout").asText()));
        double factor = priceFactor.apply(body);
        var data = M.createArrayNode();
        var meta = M.createArrayNode();
        for (Hotel h : hotels) {
            double total = Math.round(h.nightly() * nights * factor * 100) / 100.0;
            var d = data.addObject();
            d.put("hotelId", h.id());
            var rt = d.putArray("roomTypes").addObject();
            rt.put("offerId", "TEMP-" + UUID.randomUUID());
            rt.putObject("offerRetailRate").put("amount", total).put("currency", "EUR");
            var rate = rt.putArray("rates").addObject();
            rate.put("occupancyNumber", 1).put("maxOccupancy", 10).put("name", "Double Room for " + h.name())
                    .put("boardName", "Breakfast Included").put("mappedRoomId", 555);
            rate.putObject("cancellationPolicies").put("refundableTag", "RFN");
            rate.putObject("retailRate").putArray("total").addObject().put("amount", total).put("currency", "EUR");
            var m = meta.addObject();
            m.put("id", h.id()).put("name", h.name()).put("latitude", h.lat()).put("longitude", h.lon());
            m.put("main_photo", "https://img.example/" + h.id() + ".jpg").put("rating", 4.2).put("review_count", 33);
            m.put("city_name", "Testville").put("country_code", "es");
            if (h.stars() > 0) m.put("stars", h.stars());
        }
        var root = M.createObjectNode();
        root.set("data", data);
        root.set("hotels", meta);
        root.put("sandbox", true);
        return M.writeValueAsString(root);
    }

    private static void respond(HttpExchange ex, int status, String body) throws IOException {
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, out.length);
        try (var os = ex.getResponseBody()) { os.write(out); }
    }
}
