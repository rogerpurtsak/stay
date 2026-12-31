# Stay

Group accommodation picker: create a trip (place, radius, dates, party size), invite friends, swipe on stays,
and match on the ones everyone likes.

- `backend/` — Java 17, Spring Boot 3.4, PostgreSQL, Flyway
- `src/`, `App.tsx` — Expo SDK 58 / React Native app (TypeScript, NativeWind)

Stays come from one of two **providers**, selected on the server with `STAY_PROVIDER`:

| Mode | `STAY_PROVIDER` | Needs | What you get |
|---|---|---|---|
| Offline demo (default) | `mock` | nothing | The 40 fictional seeded listings, deterministic, generic booking links |
| Nuitée LiteAPI **sandbox** | `liteapi-sandbox` | a free sandbox key | Real hotel content and **sandbox** (test) prices for your trip's place, dates and party. No booking. |

> The sandbox is not live inventory and not proof of commercial rights. Sandbox cards say
> "Sandbox • booking not available" and have no Book button. No reservations, prebook or payments exist in this app.

## Run it locally

### 1. Database

```bash
cd backend
docker compose up -d        # Postgres 16 on localhost:5433 (db/user/password: stay/postgres/postgres)
```

### 2. Backend configuration

```bash
cp backend/.env.example backend/.env.local     # .env.local is git-ignored
```

Edit `backend/.env.local`. At minimum set `JWT_SECRET` to a random string of 32+ characters.
Spring does not read `.env` files by itself, so export it into your shell when starting the server:

```bash
cd backend
set -a; . ./.env.local; set +a
./gradlew bootRun                # http://localhost:8080  (GET /health -> {"status":"ok"})
```

Flyway applies all migrations on startup (including upgrading an existing database in place; nothing is reset).

### 3. Mobile app

```bash
cp .env.example .env.local       # EXPO_PUBLIC_API_URL must be reachable from your phone, e.g. http://192.168.0.15:8080
npm install                      # .npmrc sets legacy-peer-deps (an optional datetimepicker peer conflicts with RN 0.88)
npx expo start --lan             # scan the QR code with Expo Go (SDK 58)
```

`EXPO_PUBLIC_*` values are bundled into the app: **never put the sandbox key there.** The key only ever lives in the
backend environment.

## Sandbox mode (LiteAPI)

1. Create a free account at <https://connect.nuitee.com/> and copy your **sandbox** key from
   *Developer tools → API Keys* (no credit card needed).
2. In `backend/.env.local`:

   ```properties
   STAY_PROVIDER=liteapi-sandbox
   LITEAPI_SANDBOX_KEY=your-sandbox-key
   LITEAPI_CURRENCY=EUR               # optional, default EUR
   LITEAPI_GUEST_NATIONALITY=EE       # optional, default EE (a prototype assumption, not inferred per user)
   ```
3. Restart the backend (`set -a; . ./.env.local; set +a; ./gradlew bootRun`). No code edits are needed.
   With `STAY_PROVIDER=liteapi-sandbox` and no key the server refuses to start with an explanatory message.
   An unknown `STAY_PROVIDER` value also fails startup.
4. Create a trip in the app with **future dates** and pick the destination **from the search results** (the app needs its
   coordinates). The deck is then built from LiteAPI.

Environment variables (all server-side):

| Variable | Default | Notes |
|---|---|---|
| `STAY_PROVIDER` | `mock` | `mock` or `liteapi-sandbox` |
| `LITEAPI_SANDBOX_KEY` | – | Required only in sandbox mode. Sent only in the `X-API-Key` header. Never logged or returned. |
| `LITEAPI_BASE_URL` | `https://api.liteapi.travel/v3.0` | Override only for a **loopback** local stub (`http://localhost:…`); any other host is rejected at startup so the key cannot be sent elsewhere |
| `LITEAPI_CURRENCY` | `EUR` | Prices are requested and shown in this currency; offers in another currency are ignored, never converted |
| `LITEAPI_GUEST_NATIONALITY` | `EE` | ISO-3166 alpha-2 |
| `LITEAPI_SEARCH_LIMIT` | `40` | Hotels per trip search |

Tunables in `backend/src/main/resources/application.properties`: connect timeout 3 s, upstream `timeout` 8 s, client read
timeout 15 s, total deadline 20 s, at most **one** retry (honours `Retry-After`, capped, with jitter), 4 requests/s shared limiter
(sandbox limit is 5/s), 2 concurrent calls, quote TTL 300 s.

### What the integration does

- One `POST /hotels/rates` per trip search with the trip's coordinates, radius (km → integer metres), dates, `occupancies: [{"adults": N}]`,
  `maxRatesPerHotel: 1`, `roomMapping: true`, `includeHotelData: true`. Hotel content comes from `hotels[]`, prices from `data[]`, joined on the hotel id.
- If `hotels[]` is absent: one bounded `GET /data/hotels?hotelIds=…`, then at most 5 single `GET /data/hotel` lookups. Hotels without real
  content are skipped, never invented.
- **The card shows the room you would actually get**, not just the hotel: the cheapest offer that fits the whole party comes with its room name,
  board (e.g. breakfast included) and cancellation tag, and `mappedRoomId` links it to the hotel's room content (that room's own photos, beds, size).
  Room content comes from `GET /data/hotel` and is loaded lazily for the top 3 cards when the deck loads and for one more card per swipe (never one call per
  card in the deck); photos are ordered room first, facade/building shots last.
- The cheapest valid, complete offer is used: `offerRetailRate` (or the room's `retailRate.total`), positive, in the requested currency.
  Alternative offers are never summed. Prices are the whole party for the whole stay; the nightly figure is total ÷ nights, for display only.
- Fees payable at the property (`taxesAndFees[].included == false`) are shown separately; if the provider gives no breakdown the UI says
  taxes and fees *may not be included* rather than claiming an all-in price.
- Only `POST /hotels/rates`, `GET /data/hotels` and `GET /data/hotel` are ever called. No prebook, book, payment, price-index or places endpoints.
- Failures are never papered over with mock data. Mapped errors (stable `code` in the JSON error body): `STAY_PROVIDER_UNAVAILABLE`/
  `_RATE_LIMITED` (503, retryable), `STAY_PROVIDER_AUTH`/`_REJECTED`/`_BAD_RESPONSE`/`_NOT_SANDBOX` (502), `TRIP_LOCATION_MISSING`/`TRIP_DATES_PAST` (422).
  "No availability" (HTTP 200 + error code 2001, or an empty result) is a valid empty deck.

### MVP limitations

- **One room for the whole party** (`guests` = adults, 1–10). No automatic room splitting, no children.
- Vibe is kept as a preference but is not mapped to provider tags (none are invented); it only filters the mock data.
- Guest rating is out of 10 (observed in real sandbox responses, e.g. 8.5) and shown as `★ 8.5/10`, separately from the star class;
  values outside 0–10 are hidden.
- Destination search still uses the public Nominatim endpoint from the app (existing behaviour). Its usage policy forbids heavy/autocomplete use:
  review it and switch to a compliant geocoder before any external rollout.
- Trips created before this change have no coordinates: in sandbox mode they show "This trip has no map location" and must be recreated
  (the app never searches worldwide).

### Data retention

| Where | What | Lifetime |
|---|---|---|
| `stays` (Postgres) | provider **identity** (`source`, `external_id`) + a minimal display snapshot: name, place, address, coordinates, rating, trimmed description, photo **URLs** (not copies) | until you delete it; refreshed whenever the property is seen again |
| `trip_candidates` | which properties are in a trip's shared deck, and their order | with the trip |
| `trips.deleted_at` | a trip deleted by its owner (hidden everywhere, invite answers 410) | hard-deleted with all its data 30 days later |
| `trip_changes` | who edited the trip or its filters, as a sentence for the Activity feed | with the trip |
| `swipes` | votes, as before | with the trip |
| server memory | per-search results incl. trip-specific prices/availability | 5 minutes (bounded to 100 searches); lost on restart |
| server memory | room content (room photo URLs, beds, size) per hotel | 6 hours (bounded to 300 hotels); lost on restart, re-fetched lazily |

**Never stored:** prices, availability, offer ids, API responses. After the TTL a card shows "Price expired" until a member taps *Refresh prices*.
Whether storing the display snapshot is permitted under Nuitée's sandbox/production terms has **not** been verified. A rights review is required
before public rollout. To purge provider content: `DELETE FROM stays WHERE source = 'LITEAPI_SANDBOX';` (this also removes the votes on those stays).
Production access, pricing, look-to-book ratios and permitted caching/display need separate approval from Nuitée.

## Managing a trip

Trip Room has a single **⋯** menu: *Edit trip* and *Delete trip* (owner), *Leave trip* (members), *Filters* and *Share invite* (everyone).

| Endpoint | Who | What |
|---|---|---|
| `PATCH /api/trips/{id}` | owner (`403 TRIP_OWNER_ONLY` otherwise) | Any of `startDate`, `endDate`, `guests`, `radiusKm`, or a new destination as `locationName` + `latitude` + `longitude`. Validated like a new trip. Returns `{trip, changed, votesReset, removedStays}` |
| `PUT /api/trips/{id}/filters` | any member | `{minPricePerPerson, maxPricePerPerson, minStars, sort}`: budget range per person per night (whole-stay price ÷ nights ÷ guests) in the display currency, either bound optional; 1–5 stars; `RECOMMENDED` or `PRICE_ASC`. `null`/omitted clears a filter |
| `GET /api/trips/{id}/stays/prices` | any member | `{currency, guests, prices}`: the current per-person nightly price of every stay in the trip's deck, ascending, ignoring filters and swipes (drives the budget slider) |
| `DELETE /api/trips/{id}` | owner | Soft delete |

- **Dates, destination or guests changed → everyone's votes, likes and matches are reset** (prices, availability and the offered
  room all change) and the deck is searched again. The app asks for confirmation first. New matches emit `match_created` again.
- **Only the radius changed → votes are kept.** A smaller radius removes provider properties now outside it (with their votes);
  a larger one appends newly found properties on the next deck load.
- Every search-affecting edit bumps the trip's `deck_version`; a search that was still running for the old trip is discarded and
  redone for the new one, so a deck never mixes old and new dates.
- **Filters** apply to the swipe deck only (never to Liked/Matches; votes are kept). A property with an unknown star class does not
  pass a star filter. A property whose price has expired stays visible until it is re-quoted (its price cannot be checked). Prices are
  never converted. `X-Deck-Hidden-By-Filters` tells the app how many unswiped cards are hidden, so it can say "No stays match your filters".
  The demo (mock) listings got a fictional star class from their nightly price (V8) so the filter also works offline.
- **Delete** hides the trip for every member at once; all its routes and its invite code answer `410 TRIP_DELETED` ("This trip was deleted
  by its owner"). After 30 days (`stay.trips.deleted-retention-days`) a scheduled job hard-deletes it with all its data; the invite then answers 404.
- Edits and filter changes appear in the trip's Activity ("Anna changed the dates. Everyone's votes were reset.").

## Analytics events

Behavioural signals for the core loop (create trip → invite → swipe → match), written as one JSON object per line at INFO on the
`analytics` logger (no database table yet). Only ids and coarse facts are logged: no names, e-mails, destinations, invite codes, prices
or provider payloads. Events inside a transaction are written after commit, so a rejected or rolled-back action logs nothing.

```bash
grep -o '{"event".*' backend.log | jq .     # or point a log aggregator at the analytics logger
```

| Event | When | Fields (besides `event`, `ts`) |
|---|---|---|
| `trip_created` | `POST /api/trips` succeeded | `tripId`, `userId`, `guests`, `radiusKm`, `nights`, `hasCoordinates`, `providerMode` |
| `friend_joined` | a **new** member was added via `POST /api/trips/{code}/join` (re-joining logs nothing) | `tripId`, `userId` (absent for guests), `guest`, `memberCount` |
| `swipe_made` | a **new** vote was recorded (like or pass; retried/duplicate votes log nothing) | `tripId`, `userId`, `stayId`, `liked`, `source` |
| `like_made` | additionally, when that new vote is a like | `tripId`, `userId`, `stayId`, `source` |
| `match_created` | the like that first brings a stay to 2 likes in a trip | `tripId`, `stayId`, `userId` (who completed it), `likeCount`, `memberCount`, `source` |
| `booking_button_clicked` | the app reports a tap on a stay's booking link (`POST /api/trips/{id}/events`) | `tripId`, `userId`, `stayId`, `source` |
| `trip_updated` | the owner changed something that affects the search | `tripId`, `userId`, `changed` (e.g. `dates,radius`), `votesReset`, `removedStays` |
| `trip_filters_changed` | a member changed the shared filters | `tripId`, `userId`, `minPricePerPerson`, `maxPricePerPerson`, `minStars`, `sort`, `currency` |
| `trip_deleted` | the owner deleted the trip | `tripId`, `userId`, `memberCount` |

- `match_created` is emitted **exactly once per (trip, stay)**: the `trip_matches` table (V7) records the first match with a primary key, so
  concurrent likes, retries and unlike → re-like never repeat it. Matches that existed before V7 are backfilled and not announced.
- `booking_button_clicked` is accepted only from a trip member, for a stay in that trip's deck that actually has a booking link. Sandbox
  (LiteAPI) properties are never bookable: the app shows no Book button and the endpoint rejects them with `422 BOOKING_NOT_AVAILABLE`,
  so there is never a booking signal for a sandbox stay. Clients cannot report any other event type.
- `source` is `MOCK` or `LITEAPI_SANDBOX`, so demo and sandbox behaviour can be told apart.

## Tests

Backend (needs Docker for the throw-away Postgres that Testcontainers starts; no API key, no internet):

```bash
cd backend
./gradlew test
```

- unit: trip validation, offer selection / nights / currency arithmetic, DTO mapping with nulls and malformed content, property validation, provider selection and fail-fast config
- HTTP contract tests (`MockRestServiceServer`, **synthetic** fixtures in `src/test/resources/liteapi/`): path/headers/body, metadata↔price merge, fallbacks,
  401/403/429/5xx/timeouts, retry budget, 200 error envelopes, no booking/payment calls
- integration against real Postgres (`SandboxModeIntegrationTest` drives the real HTTP client against a loopback stub): shared deck, stable ids, independent
  per-trip quotes, expired/unavailable quotes, refresh, coalescing, races, membership checks, duplicate votes; `MockModeIntegrationTest`;
  `MigrationUpgradeTest` (existing V5 data upgrades without losing swipes or ids; existing matches are backfilled);
  `AnalyticsIntegrationTest` (each event once per real action, none for duplicates/re-joins, one `match_created` under concurrent likes,
  booking clicks rejected for sandbox stays)

> Docker Engine 29+ requires Testcontainers ≥ 1.21.4; `build.gradle.kts` pins it.

Mobile:

```bash
npm run typecheck      # tsc --noEmit
npm test               # jest-expo: price/quote formatting, error mapping, swipe submission, trip request body,
                       # swipe physics, image prefetching, booking clicks, post-sign-in navigation
```

### Opt-in live sandbox smoke test

Not part of the default run or CI. Makes one real `POST /hotels/rates` (plus the bounded fallbacks if needed), books nothing, and prints only a redacted summary:

```bash
cd backend
LITEAPI_SANDBOX_KEY=your-sandbox-key ./gradlew test -PliteapiSmoke
# optional: SMOKE_LAT=59.437 SMOKE_LON=24.7536 SMOKE_RADIUS_M=10000
```

### Manual end-to-end checklist (sandbox mode)

1. Create a trip for 4 adults, 10 km, dates in the future; pick the place from the search list.
2. A second account joins with the invite code. Both see the same cards in the same order; names, photos and prices come from LiteAPI.
3. Both like the same card → it appears in Matches with 2/2. Reload/restart the app and backend → votes and the deck persist.
4. Create a second trip with the same place but different dates → the same hotel shows a different, independent price.
5. A far-future/remote location → "No available properties". Wrong key or no network → an error screen with retry, never mock cards.
6. Wait 5 minutes (or restart the backend) → cards show "Price expired" and a *Refresh prices* banner.

## Troubleshooting

- **Server won't start: `requires LITEAPI_SANDBOX_KEY`** — you set `STAY_PROVIDER=liteapi-sandbox` without a key; export the variables (`set -a; . ./.env.local; set +a`).
- **`STAY_PROVIDER_AUTH` (502)** — the key was rejected. Use the *sandbox* key from Developer tools → API Keys.
- **Empty deck in sandbox mode** — the sandbox may have no inventory for that place/dates; try a major city and dates 1–3 months out.
- **`TRIP_DATES_PAST` / `TRIP_LOCATION_MISSING`** — create a new trip.
- **Phone can't reach the API** — `EXPO_PUBLIC_API_URL` must be your computer's LAN IP, not `localhost`, and the phone must be on the same Wi-Fi.
- **Testcontainers can't find Docker** — start Docker Desktop.
