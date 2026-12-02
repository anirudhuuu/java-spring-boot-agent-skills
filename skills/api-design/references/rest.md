# REST API design

## Resources and URLs

- Plural nouns for collections, ids for items: `/orders`, `/orders/{orderId}`.
- Nest only for true ownership, at most one level: `/orders/{orderId}/lines`. Otherwise filter: `/payments?orderId=42`.
- Lowercase, hyphenated paths: `/shipping-addresses`. camelCase JSON fields.
- Actions that aren't CRUD become sub-resources or commands: `POST /orders/{id}/cancel`, `POST /payments/{id}/refunds`.
- No verbs in paths for CRUD (`/getOrders`, `/createOrder`).

## Methods

| Method | Use | Safe | Idempotent | Typical success |
|---|---|---|---|---|
| GET | Read | yes | yes | 200 |
| POST | Create, or run a command | no | no (make it so with a key) | 201 + `Location`, or 202 / 200 |
| PUT | Replace whole resource | no | yes | 200 / 204 |
| PATCH | Partial update (JSON Merge Patch) | no | not necessarily | 200 |
| DELETE | Remove | no | yes | 204 (also on repeat) |

## Status codes

| Code | When |
|---|---|
| 200 / 201 / 202 / 204 | OK / created / accepted for async processing / no body |
| 400 | Malformed or invalid input (validation errors listed) |
| 401 | Not authenticated |
| 403 | Authenticated but not allowed |
| 404 | Not found, **or** not visible to this caller (don't leak existence) |
| 409 | Conflicts with current state (cancel a shipped order, duplicate key, version mismatch) |
| 412 | `If-Match` precondition failed (optimistic concurrency) |
| 422 | Well-formed but violates a business rule (use either 409 or 422 consistently) |
| 429 | Rate limited (send `Retry-After`) |
| 500 / 503 | Server bug / temporarily unavailable |

Never return 200 with `{"success": false}`.

## Errors

One format everywhere: RFC 9457 Problem Details (`application/problem+json`).

```json
{
  "type": "https://api.example.com/problems/insufficient-stock",
  "title": "Insufficient stock",
  "status": 409,
  "detail": "Only 2 units of SKU A1 are available.",
  "instance": "/orders/42",
  "sku": "A1",
  "available": 2
}
```

For validation errors, add an `errors` array of `{ "field": "quantity", "message": "must be positive" }`. Error `type` URIs are stable identifiers clients can switch on.

## Pagination, filtering, sorting

- **Cursor (keyset) pagination** for large or changing data: `GET /orders?limit=50&after=eyJpZCI6MTIzfQ` → response includes `nextCursor`. Stable and fast at any depth.
- **Offset pagination** (`page`, `size`) only for small, admin-style lists. Deep offsets get slow and skip/duplicate rows when data changes.
- Always cap `limit` (e.g. max 100) and have a default.
- Filters as query params: `?status=OPEN&createdAfter=2026-01-01T00:00:00Z`. Sorting: `?sort=-createdAt,id`.

```json
{ "items": [ ... ], "nextCursor": "eyJpZCI6MTczfQ" }
```

## Idempotency and concurrency

- `POST` commands accept an `Idempotency-Key` header; store key + response for ~24 h and replay the stored response on repeats.
- Return an `ETag` (entity version) on reads; require `If-Match` on updates to prevent lost updates → 412 on mismatch.
- Long-running work: return `202 Accepted` with a status resource (`Location: /exports/123`).

## Data conventions

- Timestamps: ISO-8601 in UTC (`2026-12-02T10:15:30Z`). Dates without time: `2026-12-02`.
- Money: `{ "amount": "19.99", "currency": "EUR" }`, amount as a string to avoid float rounding.
- Ids: opaque strings to clients, even if numeric internally.
- Enums: UPPER_SNAKE strings; clients must tolerate unknown values.
- Omit or `null` for absent values, consistently. Empty list `[]` for none, never `null`.

## Versioning

- Prefer evolving without versions (additive changes).
- When you must break: a new major version in the path (`/v2/orders`) for public APIs, or a media-type/header version. Spring Framework 7 supports versioned request mappings.
- Announce deprecations with the `Deprecation` and `Sunset` headers and a date; measure usage before removal.

## Security and limits

- HTTPS only. Auth on every endpoint (OAuth2 bearer tokens for APIs).
- Check that the caller may access **this** resource (object-level authorisation), not just the endpoint.
- Limit request size, page size and rate. Validate every input.
