package com.stay.stays;

import com.stay.users.User;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/trips/{tripId}/stays")
public class StayController {

    /** Number of properties in the trip's shared deck, including ones already swiped. */
    public static final String DECK_TOTAL_HEADER = "X-Deck-Total";
    /** Number of not-yet-swiped cards the trip's filters are hiding (0 when no filter is set). */
    public static final String DECK_HIDDEN_HEADER = "X-Deck-Hidden-By-Filters";

    private final StayDeckService deckService;

    public StayController(StayDeckService deckService) {
        this.deckService = deckService;
    }

    @GetMapping
    public ResponseEntity<List<StayResponse>> getDeck(@PathVariable UUID tripId, @AuthenticationPrincipal User user) {
        return toResponse(deckService.deck(user, tripId));
    }

    @PostMapping("/refresh")
    public ResponseEntity<List<StayResponse>> refresh(@PathVariable UUID tripId, @AuthenticationPrincipal User user) {
        return toResponse(deckService.refresh(user, tripId));
    }

    /** Per-person nightly prices of the trip's deck, for the budget range slider. */
    @GetMapping("/prices")
    public StayDeckService.PriceList prices(@PathVariable UUID tripId, @AuthenticationPrincipal User user) {
        return deckService.prices(user, tripId);
    }

    @GetMapping("/{stayId}")
    public StayResponse getStay(@PathVariable UUID tripId, @PathVariable UUID stayId,
                                @AuthenticationPrincipal User user) {
        return deckService.detail(user, tripId, stayId);
    }

    private static ResponseEntity<List<StayResponse>> toResponse(StayDeckService.Deck deck) {
        return ResponseEntity.ok()
                .header(DECK_TOTAL_HEADER, String.valueOf(deck.totalCandidates()))
                .header(DECK_HIDDEN_HEADER, String.valueOf(deck.hiddenByFilters()))
                .body(deck.stays());
    }
}
