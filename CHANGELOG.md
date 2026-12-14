# Changelog

## 14 December 2026 · Source updates

- Checkout rejects carts over Stripe’s 100-line limit before creating an order. Multiple units of a product count as one line.
- Added tests for duplicate reviews, removing cart items, expanding reviews and identifying the author after a reload.
- The frontend now checks generated browser clients against the backend specification. Stripe webhook payloads stay on the server.
- The API and frontend no longer publish or deploy automatically from `master`. Production releases use the maintained release runner.

The regression tests above are in [API b6a14145](https://github.com/Sunagatov/Iced-Latte/commit/b6a141458ef9b4612007ae0701f554af9859635a) and [frontend 47c87d16](https://github.com/Sunagatov/Iced-Latte-Frontend/commit/47c87d16a402c4a59f2339630c2f7d3d1c7ea94c).
