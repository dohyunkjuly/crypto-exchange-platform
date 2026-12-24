import json
from decimal import Decimal

import httpx
import pytest

from bots.clients.spot_client import SpotApiError
from bots.clients.web_client import WebAsyncClient

BFF = "http://web-bff:8081"
RFC_6238_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"


def client_for(handler) -> tuple[WebAsyncClient, list[httpx.Request]]:
    seen: list[httpx.Request] = []

    def record(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        return handler(request)

    client = WebAsyncClient(bff_url=BFF)
    client._session = httpx.AsyncClient(transport=httpx.MockTransport(record))
    return client, seen


def ok(data, **headers) -> httpx.Response:
    return httpx.Response(200, headers=headers,
                          json={"status": 200, "code": 0, "data": data, "message": "OK"})


class TestDevEndpoints:
    async def test_money_goes_out_as_a_decimal_string(self):
        client, seen = client_for(lambda request: ok({}))
        await client.dev_fund("bot@example.com", "USDT", Decimal("1500.50"), "ref-1")

        assert seen[0].url.path == "/dev/fund"
        assert json.loads(seen[0].content)["amount"] == "1500.5"

    async def test_a_stack_without_the_dev_profile_says_so(self):
        client, _ = client_for(lambda request: httpx.Response(404, json={"code": 1004, "message": "gone"}))
        with pytest.raises(SpotApiError, match="dev profile"):
            await client.create_dev_accounts(1, "bot", "100")


class TestTotp:
    def test_matches_the_rfc_6238_vectors(self):
        assert WebAsyncClient._totp(RFC_6238_SECRET, at=59) == "287082"
        assert WebAsyncClient._totp(RFC_6238_SECRET, at=1_111_111_109) == "081804"


class TestLogin:
    async def test_answers_the_challenge_with_a_code_and_keeps_the_token(self, monkeypatch):
        monkeypatch.setattr("bots.clients.web_client.time.time", lambda: 59)

        def handler(request: httpx.Request) -> httpx.Response:
            if request.url.path == "/bff/auth/login":
                return ok({"mfaRequired": True, "challengeToken": "challenge-1"})
            if request.url.path == "/bff/auth/login/mfa":
                return ok({"email": "bot@example.com"}, **{"X-Session-Token": "token-1"})
            return ok({"email": "bot@example.com"})

        client, seen = client_for(handler)
        user = await client.login("bot@example.com", "pw", RFC_6238_SECRET)
        await client.get_me()

        assert user == {"email": "bot@example.com"}
        assert json.loads(seen[1].content) == {"challengeToken": "challenge-1", "code": "287082"}
        assert seen[0].headers["X-Session-Delivery"] == "bearer"
        assert "Authorization" not in seen[0].headers
        assert seen[2].headers["Authorization"] == "Bearer token-1"
