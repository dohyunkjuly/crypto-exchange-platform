import hashlib
import hmac
import json
import time
from decimal import Decimal
from typing import Any
from urllib.parse import quote, urlencode

import httpx
import websockets

from ..utils.money import fmt

__all__ = ["SpotAsyncClient", "SpotApiError"]


class SpotApiError(Exception):
    def __init__(self, status: int, code: int | None, message: str, path: str):
        self.status = status
        self.code = code
        self.message = message
        self.path = path
        super().__init__(f"{path} -> HTTP {status} code {code}: {message}")


class SpotAsyncClient:

    def __init__(
        self,
        api_key: str | None = None,
        api_secret: str | None = None,
        *,
        api_url: str = "http://localhost:8080",
        dev_url: str = "http://localhost:8081",
        request_timeout: float = 15.0,
    ):
        self.api_key = api_key
        self.api_secret = api_secret
        self.request_timeout = request_timeout

        self._api_url = api_url.rstrip("/")
        self._dev_url = dev_url.rstrip("/")
        self._ws_url = self._api_url.replace("https://", "wss://").replace("http://", "ws://") + "/v1/ws"

        self._session = None
        self._ws_request_id = 0

    @classmethod
    async def create(cls, api_key: str | None = None, api_secret: str | None = None,
                     **options: Any) -> "SpotAsyncClient":
        client = cls(api_key, api_secret, **options)
        await client._init_session()
        return client

    async def _init_session(self) -> None:
        if self._session is None or self._session.is_closed:
            self._session = httpx.AsyncClient(timeout=self.request_timeout)

    async def close(self) -> None:
        if self._session is not None and not self._session.is_closed:
            await self._session.aclose()

    @staticmethod
    def _get_timestamp() -> int:
        return int(time.time() * 1000)

    @staticmethod
    def _generate_signature(api_secret: str, timestamp: str, method: str, path: str, body: str = "") -> str:
        payload = f"{timestamp}{method.upper()}{path}{body}"
        return hmac.new(api_secret.encode(), payload.encode(), hashlib.sha256).hexdigest()

    def _signed_headers(self, method: str, path: str, body: str = "") -> dict[str, str]:
        if not self.api_key or not self.api_secret:
            raise ValueError(f"{method} {path} needs an API key, and this client has none")
        timestamp = str(self._get_timestamp())
        return {
            "X-ACCESS-KEY": self.api_key,
            "X-ACCESS-TIMESTAMP": timestamp,
            "X-ACCESS-SIGN": self._generate_signature(self.api_secret, timestamp, method, path, body),
        }

    @staticmethod
    def _to_wire(value: Any) -> Any:
        return fmt(value) if isinstance(value, Decimal) else value

    @staticmethod
    def _order_path(order_id: str | None, client_order_id: str | None) -> str:
        if order_id:
            return f"/v1/orders/{quote(order_id)}"
        if client_order_id:
            return f"/v1/orders/by-client-id/{quote(client_order_id)}"
        raise ValueError("either order_id or client_order_id must be provided")

    async def _request(self, method: str, base_url: str, path: str, *, signed: bool = False,
                       params: dict | None = None, body: dict | None = None) -> Any:
        if self._session is None or self._session.is_closed:
            await self._init_session()

        query = urlencode({k: self._to_wire(v) for k, v in (params or {}).items() if v is not None})
        if query:
            path = f"{path}?{query}"
        body_text = ""
        if body is not None:
            body_text = json.dumps({k: self._to_wire(v) for k, v in body.items() if v is not None},
                                   separators=(",", ":"))

        headers = self._signed_headers(method, path, body_text) if signed else {}
        if body_text:
            headers["Content-Type"] = "application/json"
        response = await self._session.request(method, base_url + path, headers=headers,
                                               content=body_text.encode() if body_text else None)
        return self._parse_response(response, path)

    @staticmethod
    def _parse_response(response: httpx.Response, path: str) -> Any:
        try:
            answer = response.json()
        except ValueError:
            raise SpotApiError(response.status_code, None, response.text[:200], path) from None
        if response.is_success:
            return answer.get("data")
        raise SpotApiError(response.status_code, answer.get("code"), answer.get("message") or "", path)

    async def api_request(self, method: str, path: str, *, signed: bool = False,
                          params: dict | None = None, body: dict | None = None) -> Any:
        return await self._request(method, self._api_url, path, signed=signed, params=params, body=body)

    async def dev_request(self, method: str, path: str, *, body: dict | None = None) -> Any:
        try:
            return await self._request(method, self._dev_url, path, body=body)
        except SpotApiError as e:
            if e.status == 404:
                raise SpotApiError(404, e.code, f"{self._dev_url}{path} not found: /dev only exists "
                                   "on a stack running the dev profile", path) from None
            raise

    async def create_dev_accounts(self, count: int, label: str, fund: str) -> dict:
        return await self.dev_request("POST", "/dev/accounts",
                                      body={"count": count, "label": label, "fund": fund})

    async def dev_fund(self, email: str, asset: str, amount: Decimal | str, reference: str) -> dict:
        return await self.dev_request("POST", "/dev/fund", body={
            "email": email, "asset": asset, "amount": amount, "reference": reference})

    async def get_server_time(self) -> dict:
        return await self.api_request("GET", "/v1/time")

    async def get_markets_info(self) -> dict:
        return await self.api_request("GET", "/v1/markets/info")

    async def get_tickers(self) -> list[dict]:
        return await self.api_request("GET", "/v1/markets/tickers")

    async def get_ticker(self, symbol: str) -> dict:
        return await self.api_request("GET", f"/v1/markets/{quote(symbol)}/ticker")

    async def get_depth(self, symbol: str, limit: int | None = None, grouping: str | None = None) -> dict:
        return await self.api_request("GET", f"/v1/markets/{quote(symbol)}/depth",
                                      params={"limit": limit, "grouping": grouping})

    async def get_recent_trades(self, symbol: str, limit: int | None = None) -> list[dict]:
        return await self.api_request("GET", f"/v1/markets/{quote(symbol)}/trades", params={"limit": limit})

    async def get_candles(self, symbol: str, interval: str, limit: int | None = None,
                          start_time: str | None = None, end_time: str | None = None) -> list[dict]:
        return await self.api_request("GET", f"/v1/markets/{quote(symbol)}/candles", params={
            "interval": interval, "limit": limit, "startTime": start_time, "endTime": end_time})

    async def get_account(self) -> dict:
        return await self.api_request("GET", "/v1/account", signed=True)

    async def get_balances(self) -> list[dict]:
        return await self.api_request("GET", "/v1/wallet/balances", signed=True)

    async def get_my_trades(self, symbol: str | None = None, limit: int | None = None,
                            start_time: str | None = None, end_time: str | None = None) -> list[dict]:
        return await self.api_request("GET", "/v1/trades", signed=True, params={
            "symbol": symbol, "limit": limit, "startTime": start_time, "endTime": end_time})

    async def get_open_orders(self, symbol: str | None = None) -> list[dict]:
        return await self.api_request("GET", "/v1/orders/open", signed=True, params={"symbol": symbol})

    async def get_order_history(self, symbol: str | None = None, limit: int | None = None,
                                start_time: str | None = None, end_time: str | None = None) -> list[dict]:
        return await self.api_request("GET", "/v1/orders", signed=True, params={
            "symbol": symbol, "limit": limit, "startTime": start_time, "endTime": end_time})

    async def get_order(self, order_id: str) -> dict:
        return await self.api_request("GET", f"/v1/orders/{quote(order_id)}", signed=True)

    async def create_order(
        self,
        symbol: str,
        side: str,
        order_type: str,
        quantity: Decimal | None = None,
        price: Decimal | None = None,
        time_in_force: str | None = None,
        quote_order_qty: Decimal | None = None,
        stop_price: Decimal | None = None,
        trailing_delta_bps: int | None = None,
        client_order_id: str | None = None,
        self_trade_prevention_mode: str | None = None,
    ) -> dict:
        return await self.api_request("POST", "/v1/orders", signed=True, body={
            "symbol": symbol,
            "side": side,
            "orderType": order_type,
            "timeInForce": time_in_force,
            "price": price,
            "stopPrice": stop_price,
            "quantity": quantity,
            "quoteOrderQty": quote_order_qty,
            "clientOrderId": client_order_id,
            "selfTradePreventionMode": self_trade_prevention_mode,
            "trailingDeltaBps": trailing_delta_bps,
        })

    async def amend_order(
        self,
        order_id: str | None = None,
        client_order_id: str | None = None,
        price: Decimal | None = None,
        stop_price: Decimal | None = None,
        quantity: Decimal | None = None,
        quote_order_qty: Decimal | None = None,
    ) -> dict:
        path = self._order_path(order_id, client_order_id)
        return await self.api_request("PATCH", path, signed=True, body={
            "price": price, "stopPrice": stop_price,
            "quantity": quantity, "quoteOrderQty": quote_order_qty})

    async def cancel_order(self, order_id: str | None = None, client_order_id: str | None = None) -> dict:
        return await self.api_request("DELETE", self._order_path(order_id, client_order_id), signed=True)

    async def cancel_all_orders(self, symbol: str | None = None, side: str | None = None,
                                order_type: str | None = None, scope: str | None = None) -> dict:
        return await self.api_request("DELETE", "/v1/orders/open", signed=True, params={
            "symbol": symbol, "side": side, "type": order_type, "scope": scope})

    async def ws_ticker(self, symbol: str):
        return await self._ws_open_and_subscribe("ticker", symbol)

    async def ws_trade(self, symbol: str):
        return await self._ws_open_and_subscribe("trade", symbol)

    async def ws_depth(self, symbol: str, grouping: str | None = None):
        return await self._ws_open_and_subscribe("depth", symbol, grouping=grouping)

    async def ws_depth_update(self, symbol: str):
        return await self._ws_open_and_subscribe("depthUpdate", symbol)

    async def ws_klines(self, symbol: str, interval: str):
        return await self._ws_open_and_subscribe("kline", symbol, interval=interval)

    async def ws_user_data(self):
        ws = await self._connect_websocket()
        await self._ws_login(ws)
        return ws

    async def ws_subscribe(self, ws, channel: str, symbol: str, **options: Any) -> None:
        request = {"id": self._next_ws_request_id(), "action": "subscribe",
                   "channel": channel, "symbol": symbol}
        request.update({k: v for k, v in options.items() if v is not None})
        await ws.send(json.dumps(request))

    async def ws_unsubscribe(self, ws, channel: str, symbol: str) -> None:
        await ws.send(json.dumps({"id": self._next_ws_request_id(), "action": "unsubscribe",
                                  "channel": channel, "symbol": symbol}))

    async def _ws_open_and_subscribe(self, channel: str, symbol: str, **options: Any):
        ws = await self._connect_websocket()
        await self.ws_subscribe(ws, channel, symbol, **options)
        return ws

    async def _connect_websocket(self):
        return await websockets.connect(self._ws_url, ping_interval=20, close_timeout=5)

    async def _ws_login(self, ws) -> None:
        if not self.api_key or not self.api_secret:
            raise ValueError("ws_user_data needs an API key, and this client has none")
        timestamp = str(self._get_timestamp())
        await ws.send(json.dumps({
            "id": self._next_ws_request_id(),
            "action": "auth",
            "apiKey": self.api_key,
            "timestamp": timestamp,
            "signature": self._generate_signature(self.api_secret, timestamp, "GET", "/v1/ws"),
        }))

    def _next_ws_request_id(self) -> int:
        self._ws_request_id += 1
        return self._ws_request_id
