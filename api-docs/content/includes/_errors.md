# Errors

> An error envelope over REST

```json
{ "status": 400, "code": 20008, "data": null,
  "message": "Quantity is out of range or off the step size" }
```

> The same code in a WebSocket error frame

```json
{ "type": "error", "id": 7, "code": 70005, "message": "Unknown channel" }
```

Here is the Error Code

The first three digits of a code say what kind of error it is.

| Codes | Kind |
|---|---|
| `100xx` | The request itself: validation, an unknown endpoint, the rate limit, an internal error |
| `101xx` | The API key and the signature |
| `102xx` | The account may not trade |
| `110xx` | Sub-accounts |
| `120xx` | Balances and assets |
| `200xx` | Placing an order |
| `204xx` | Cancelling an order |
| `205xx` | Amending an order |
| `206xx` | Reading orders |
| `300xx` | Market data |
| `700xx` | WebSocket |


## REST API errors

| Code | HTTP status | Message |
|---|---|---|
| `10000` | 400 | Validation failed, or the body is not valid JSON; the message says which. |
| `10001` | 404 | No such endpoint. |
| `10002` | 405 | Method not allowed on this endpoint. |
| `10003` | 429 | Too many requests. `Retry-After` says how long to wait. |
| `10099` | 500 | Internal error. |
| `10101` | 401 | Unknown API key. |
| `10102` | 401 | Bad signature. |
| `10103` | 401 | Timestamp is outside the receive window. |
| `10104` | 403 | This IP is not on the key's allowlist. |
| `10105` | 403 | The key lacks the permission for this request. |
| `10106` | 401 | API key revoked or expired. |
| `10201` | 403 | Identity verification is required to trade. |
| `10202` | 403 | A second factor must be active on the account. |
| `10203` | 403 | The account's email is not verified. |
| `10204` | 403 | The account is frozen. |
| `10205` | 403 | Trading is not available on this account. |
| `11001` | 403 | Only a master account's key may manage sub-accounts. |
| `11002` | 409 | No more sub-accounts can be created. |
| `11003` | 404 | No such sub-account. |
| `11004` | 403 | That sub-account is frozen. |
| `12001` | 400 | Insufficient balance. |
| `12002` | 404 | No such asset. |
| `20001` | 404 | No such symbol. |
| `20002` | 400 | Symbol is not open for trading. |
| `20003` | 400 | Market orders are disabled for this symbol. |
| `20004` | 400 | Stop and take-profit orders are disabled for this symbol. |
| `20005` | 400 | This time in force is not supported for this order. |
| `20006` | 400 | Price is required and must be on the tick size. |
| `20007` | 400 | Stop price is required (unless trailing) and must be on the tick size. |
| `20008` | 400 | Quantity is out of range or off the step size. |
| `20009` | 400 | A market-firing BUY requires `quoteOrderQty`. |
| `20010` | 400 | `quoteOrderQty` is not valid for this order. |
| `20011` | 400 | `trailingDeltaBps` must be between 10 and 2000, and only on a conditional order. |
| `20012` | 400 | Order notional is out of the symbol's allowed range. |
| `20013` | 400 | Too many open orders. |
| `20014` | 400 | Too many open conditional orders. |
| `20015` | 503 | This market is not available right now. |
| `20016` | 400 | `EXPIRE_BOTH` cannot be combined with `FOK`. |
| `20017` | 400 | `side` is not `BUY` or `SELL`. |
| `20018` | 400 | Unknown `orderType`. |
| `20019` | 400 | Unknown `timeInForce`. |
| `20020` | 400 | `selfTradePreventionMode` is not `EXPIRE_TAKER`, `EXPIRE_MAKER` or `EXPIRE_BOTH`. |
| `20021` | 403 | A copy account is traded by copying, not by hand. |
| `20022` | 400 | This account cannot trade this market. A lead account trades USDT markets only. |
| `20023` | 503 | Trading on this market is paused: no matching engine is running it right now. Nothing is wrong with the order; retry in a few seconds, and read `paused` on `GET /v1/markets/info`. Cancels are never refused. |
| `20401` | 409 | Order is no longer open and cannot be cancelled. |
| `20501` | 409 | This order can no longer be amended. |
| `20502` | 409 | An amend of this order is still being processed. |
| `20503` | 400 | The amend changes nothing. |
| `20504` | 400 | That field cannot be amended on this order. |
| `20601` | 404 | No such order. |
| `20602` | 400 | The time range must run forwards and span at most 90 days. |
| `30001` | 400 | Unknown candle interval. |
| `30002` | 404 | No market data for this symbol yet. |
| `30003` | 400 | Unsupported price grouping. |

## WebSocket errors

The `auth` message can also answer with `10101` to `10106`.

| Code | Message |
|---|---|
| `70001` | Malformed message; expected JSON. |
| `70002` | A symbol is required. |
| `70003` | Unknown action; use `subscribe`, `unsubscribe` or `auth`. |
| `70004` | Too many subscriptions on one connection. |
| `70005` | Unknown channel. |
| `70006` | Unknown or missing interval. |
| `70007` | Unsupported price grouping for this market. |
| `70008` | This connection is already authenticated. |
| `70009` | Too many messages on this connection. |
| `70010` | Too many connections. |
| `70099` | Internal error. |
