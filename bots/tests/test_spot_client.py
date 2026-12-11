import json

import httpx

from bots.clients.spot_client import SpotAsyncClient
from bots.utils.money import D

KEY, SECRET = "ak_test", "secret-under-test"
TS = 1_700_000_000_000
API, DEV = "http://open-api:8080", "http://web-bff:8081"

GET_BALANCES = "a3cff072747331ee67ac53a39959e41d4b71f5c463a206092dc1f2e521cc52d5"
POST_ORDER = "29e2c80096572f2d22c9099da21f99e4821ced7c1f3b45eb85f0f8f03741b86e"

sign = SpotAsyncClient._generate_signature


def client_for(handler, *, keyed: bool = True) -> tuple[SpotAsyncClient, list[httpx.Request]]:
    seen: list[httpx.Request] = []

    def record(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        return handler(request)

    key, secret = (KEY, SECRET) if keyed else (None, None)
    client = SpotAsyncClient(key, secret, api_url=API, dev_url=DEV)
    client._session = httpx.AsyncClient(transport=httpx.MockTransport(record))
    return client, seen


def ok(data) -> httpx.Response:
    return httpx.Response(200, json={"status": 200, "code": 0, "data": data, "message": "OK"})


class TestSigning:
    def test_matches_an_independently_computed_signature(self):
        assert sign(SECRET, str(TS), "GET", "/v1/wallet/balances") == GET_BALANCES
        assert sign(SECRET, str(TS), "POST", "/v1/orders", '{"symbol":"BTCUSDT"}') == POST_ORDER

    def test_headers_carry_the_key_time_and_signature(self, monkeypatch):
        monkeypatch.setattr(SpotAsyncClient, "_get_timestamp", staticmethod(lambda: TS))
        client, _ = client_for(lambda r: ok({}))

        assert client._signed_headers("GET", "/v1/wallet/balances") == {
            "X-ACCESS-KEY": KEY, "X-ACCESS-TIMESTAMP": str(TS), "X-ACCESS-SIGN": GET_BALANCES}

class TestSignedRequests:
    async def test_the_signature_covers_the_path_that_is_actually_sent(self):
        client, seen = client_for(lambda r: ok([]))
        await client.get_open_orders("BTCUSDT")

        request = seen[0]
        path_with_query = str(request.url)[len(API):]
        assert path_with_query == "/v1/orders/open?symbol=BTCUSDT"
        assert request.headers["X-ACCESS-SIGN"] == sign(
            SECRET, request.headers["X-ACCESS-TIMESTAMP"], "GET", path_with_query)
        assert request.headers["X-ACCESS-KEY"] == KEY

    async def test_the_body_sent_is_the_body_signed(self):
        client, seen = client_for(lambda r: ok({"orderId": "1", "status": "NEW"}))
        await client.create_order("BTCUSDT", "BUY", "LIMIT", quantity=D("0.001"), price=D("30000.00"))

        request = seen[0]
        assert request.headers["X-ACCESS-SIGN"] == sign(
            SECRET, request.headers["X-ACCESS-TIMESTAMP"], "POST", "/v1/orders", request.content.decode())

    async def test_decimals_go_out_as_plain_strings(self):
        client, seen = client_for(lambda r: ok({}))
        await client.create_order("BTCUSDT", "BUY", "LIMIT", quantity=D("0.00000001"), price=D("1E+2"))

        body = json.loads(seen[0].content)
        assert body["quantity"] == "0.00000001"
        assert body["price"] == "100"
        assert all(not isinstance(v, float) for v in body.values())

class FakeSocket:
    def __init__(self):
        self.sent: list[dict] = []

    async def send(self, message: str) -> None:
        self.sent.append(json.loads(message))


class TestSocket:
    async def test_authentication_signs_a_path_the_socket_never_calls(self, monkeypatch):
        monkeypatch.setattr(SpotAsyncClient, "_get_timestamp", staticmethod(lambda: TS))
        socket = FakeSocket()
        await SpotAsyncClient(KEY, SECRET)._ws_login(socket)

        assert socket.sent == [{"id": 1, "action": "auth", "apiKey": KEY, "timestamp": str(TS),
                                "signature": sign(SECRET, str(TS), "GET", "/v1/ws")}]

