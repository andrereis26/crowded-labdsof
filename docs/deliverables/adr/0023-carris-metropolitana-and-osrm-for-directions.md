# ADR 0023: Carris Metropolitana and OSRM for directions

- Status: accepted
- Date: 2026-12-13
- Deciders: Crowded team
- Amends: [ADR 0010](0010-external-integrations.md) (the transport feed, and the route provider), [ADR 0018](0018-openstreetmap-for-maps-and-geocoding.md) (the participant app's map)

## Context

The participant opens "how to get there" for an event (FR-055, FR-056) and sees a map with the venue, the route from their approximate location when they agree to share it (SR-009), and the upcoming public transport arrivals with the disruptions the operator reports. The technical design has the app call the providers directly over HTTPS, with short timeouts, and leaves the operator and the route provider to this story. If a provider fails, the app shows the venue address and says that live data is unavailable (NFR-005).

## Options considered

Transport operator:

- **Carris Metropolitana.** An open JSON API without a key: the stops, the arrivals at a stop (scheduled, estimated and observed times) and the service alerts in the GTFS Realtime format. Browsers can call it (`Access-Control-Allow-Origin: *`). It covers 15 of the 18 municipalities of the Lisbon area.
- **STCP.** The static GTFS is under CC0 but marked archived since April 2025, and the real-time dataset has bus positions only: no arrivals and no disruptions.
- **Metro do Porto.** A static GTFS only; no real-time feed or licence was confirmed.

Route provider:

- **OpenStreetMap's public OSRM servers** (`routing.openstreetmap.de`, one per mode: foot and car). No key, open to browsers, at most one request per second, with attribution. No public transport profile.
- **openrouteservice.** Needs a key; its plans could not be read.

## Decision

- **Carris Metropolitana** is the transport operator. The app reads its stops once per visit, keeps the stops within 500 m of the venue (at most 4, with a line), asks for the arrivals at each, and shows the next two arrivals of each line, with the line's disruption from the alerts. Nothing goes through Core.
- **OSRM** gives the walking and driving route from the position the participant shared. Public transport is not routed: the arrivals near the venue take its place.
- The map is OpenStreetMap's, through `flutter_map`, as ADR 0018 says. Tiles come from `tile.openstreetmap.org` with the library's cache, which follows the cache headers; the app never downloads areas ahead or keeps tiles for use without network, which the tile policy forbids. The map carries the "© OpenStreetMap" credit.
- The position is the device's approximate one, read once after the participant agreed in the app (`geolocator`, low accuracy, rounded to about 100 m), sent only to the route provider, and never stored (SR-009, SR-017).
- Each provider is behind an adapter (`TransportApi`, `RoutingApi`, `DeviceLocation`) with a fake for tests (TR-008, ADR 0010). Responses are validated; a record that does not fit is left out and logged, and an answer that is not a list or a route is refused. The timeout is 8 seconds. The last valid arrivals stay on screen with their time when a later answer fails (NFR-005).
- When the operator has no stop near the venue, as for the Porto events of the demo data, the page says so and still shows the map and the route.

## Consequences

- Only events inside the area of Carris Metropolitana get arrivals. Another operator is a new adapter behind `TransportApi`.
- The stops list is about 6.8 MB (540 KB compressed) and is read once each time the page opens. If that becomes a problem, the next step is a small Core endpoint with the stops near an event, which this ADR would then amend.
- The public servers have no service level. Their failure shows the address and the message, as the technical design requires.
- Carris Metropolitana's terms and limits are not stated on the pages read when this was decided; the app makes at most six requests per visit.
- The app adds `flutter_map`, `latlong2`, `geolocator` and `url_launcher`.
