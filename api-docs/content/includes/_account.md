# Account

Signed endpoints. The key needs read permission.

## Get account

> Request

```shell
# Get account
GET /v1/account
```

```python
print(request("GET", "/v1/account"))
```

```javascript
console.log(await request("GET", "/v1/account"));
```

> Response

```json
{
    "status": 200,
    "code": 0,
    "data": {
        "uid": 4829301756,
        "kycLevel": "INTERMEDIATE",
        "emailVerified": true,
        "mfaEnabled": true,
        "canTrade": true,
        "key": {
            "label": "bot-1",
            "canRead": true,
            "canTrade": true,
            "canWithdraw": false,
            "expiresAt": null
        },
        "fees": {
            "makerBps": 10,
            "takerBps": 10,
            "makerPercent": "0.1000",
            "takerPercent": "0.1000",
            "tierLevel": 0,
            "tierName": "Regular",
            "custom": false
        }
    },
    "message": "OK"
}
```

Retrieve the account information.

**Rate limit:** weight 10

**HTTP request**

`GET /v1/account`

**Response parameters**

| Parameter | Type | Description |
|---|---|---|
| uid | Integer | Account id |
| kycLevel | String | `NONE`<br>`BASIC`<br>`INTERMEDIATE`<br>`ADVANCED` |
| emailVerified | Boolean | Whether the email is verified |
| mfaEnabled | Boolean | Whether a second factor is active |
| canTrade | Boolean | Whether the account may place orders. `false` while the email is unverified, KYC is below `BASIC` or the second factor is off |
| key | Object | The calling key |
| > label | String | Label given at creation |
| > canRead | Boolean | Read permission |
| > canTrade | Boolean | Trade permission |
| > canWithdraw | Boolean | Withdraw permission. Always `false`, withdrawals are not exposed on this API |
| > expiresAt | String | Expiry, ISO-8601 UTC. `null` when the key does not expire |
| fees | Object | Spot fee rates in force |
| > makerBps | Integer | Maker fee, basis points. Negative is a rebate |
| > takerBps | Integer | Taker fee, basis points |
| > makerPercent | String | Maker fee in percent |
| > takerPercent | String | Taker fee in percent |
| > tierLevel | Integer | Fee tier. Absent on a negotiated rate |
| > tierName | String | Fee tier name. Absent on a negotiated rate |
| > custom | Boolean | Whether the rate is negotiated rather than tiered |

## Get rate limits

> Request

```shell
# Get rate limits
GET /v1/account/rate-limits
```

```python
print(request("GET", "/v1/account/rate-limits"))
```

```javascript
console.log(await request("GET", "/v1/account/rate-limits"));
```

> Response

```json
{
    "status": 200,
    "code": 0,
    "data": [
        {
            "type": "REQUEST_WEIGHT",
            "window": "1m",
            "limit": 1200,
            "used": 37,
            "resetSeconds": 41
        },
        {
            "type": "ORDERS",
            "window": "10s",
            "limit": 100,
            "used": 3,
            "resetSeconds": 6
        },
        {
            "type": "ORDERS",
            "window": "1d",
            "limit": 1000,
            "used": 212,
            "resetSeconds": 52310
        }
    ],
    "message": "OK"
}
```

Retrieve how much of each rate limit is used right now. Request weight is counted for the calling
IP address, orders for the calling API key.

**Rate limit:** weight 1

**HTTP request**

`GET /v1/account/rate-limits`

**Response parameters**

| Parameter | Type | Description |
|---|---|---|
| type | String | `REQUEST_WEIGHT` or `ORDERS` |
| window | String | Length of the window: `1m`, `10s` or `1d` |
| limit | Integer | Most allowed in one window |
| used | Integer | Used in the current window |
| resetSeconds | Integer | Seconds until the window ends. `0` when nothing is used |

## Get balances

> Request

```shell
# Get balances
GET /v1/wallet/balances
```

```python
print(request("GET", "/v1/wallet/balances"))
```

```javascript
console.log(await request("GET", "/v1/wallet/balances"));
```

> Response

```json
{
    "status": 200,
    "code": 0,
    "data": [
        {
            "asset": "USDT",
            "available": "999245.12",
            "locked": "755.02",
            "total": "1000000.14",
            "version": 118
        },
        {
            "asset": "BTC",
            "available": "1.00000",
            "locked": "0",
            "total": "1.00000",
            "version": 7
        }
    ],
    "message": "OK"
}
```

Retrieve every balance the account holds.

**Rate limit:** weight 10

**HTTP request**

`GET /v1/wallet/balances`

**Response parameters**

| Parameter | Type | Description |
|---|---|---|
| asset | String | Asset symbol |
| available | String | Free to trade |
| locked | String | Held by open orders |
| total | String | `available + locked` |
| version | Integer | Row version, increases with every change to this asset. Apply a pushed `balanceChanged` only when its `version` is higher |
