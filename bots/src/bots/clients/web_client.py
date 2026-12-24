import base64
import hashlib
import hmac
import json
import struct
import time
from decimal import Decimal
from typing import Any

import httpx

from ..utils.money import fmt
from .spot_client import SpotApiError, SpotAsyncClient

__all__ = ["WebAsyncClient"]


class WebAsyncClient:

    def __init__(self, *, bff_url: str = "http://localhost:8081", request_timeout: float = 15.0):
        self.request_timeout = request_timeout

        self._bff_url = bff_url.rstrip("/")
        self._session = None
        self._session_token = None

    @classmethod
    async def create(cls, **options: Any) -> "WebAsyncClient":
        client = cls(**options)
        await client._init_session()
        return client

    async def _init_session(self) -> None:
        if self._session is None or self._session.is_closed:
            self._session = httpx.AsyncClient(timeout=self.request_timeout)

    async def close(self) -> None:
        if self._session is not None and not self._session.is_closed:
            await self._session.aclose()

    @staticmethod
    def _totp(secret: str, at: float | None = None) -> str:
        key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
        step = int((time.time() if at is None else at) // 30)
        digest = hmac.new(key, struct.pack(">Q", step), hashlib.sha1).digest()
        offset = digest[-1] & 0x0F
        number = struct.unpack(">I", digest[offset:offset + 4])[0] & 0x7FFFFFFF
        return f"{number % 1_000_000:06d}"

    async def _request(self, method: str, path: str, *, body: dict | None = None) -> httpx.Response:
        if self._session is None or self._session.is_closed:
            await self._init_session()

        headers = {"X-Session-Delivery": "bearer"}
        if self._session_token:
            headers["Authorization"] = f"Bearer {self._session_token}"
        content = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            content = json.dumps({k: fmt(v) if isinstance(v, Decimal) else v for k, v in body.items()},
                                 separators=(",", ":")).encode()
        return await self._session.request(method, self._bff_url + path, headers=headers, content=content)

    async def bff_request(self, method: str, path: str, *, body: dict | None = None) -> Any:
        return SpotAsyncClient._parse_response(await self._request(method, path, body=body), path)

    async def dev_request(self, method: str, path: str, *, body: dict | None = None) -> Any:
        try:
            return await self.bff_request(method, path, body=body)
        except SpotApiError as e:
            if e.status == 404:
                raise SpotApiError(404, e.code, f"{self._bff_url}{path} not found: /dev only exists "
                                   "on a stack running the dev profile", path) from None
            raise

    async def create_dev_accounts(self, count: int, label: str, fund: str) -> dict:
        return await self.dev_request("POST", "/dev/accounts",
                                      body={"count": count, "label": label, "fund": fund})

    async def dev_fund(self, email: str, asset: str, amount: Decimal | str, reference: str) -> dict:
        return await self.dev_request("POST", "/dev/fund", body={
            "email": email, "asset": asset, "amount": amount, "reference": reference})

    async def login(self, email: str, password: str, totp_secret: str) -> dict:
        path = "/bff/auth/login"
        response = await self._request("POST", path, body={"email": email, "password": password})
        answer = SpotAsyncClient._parse_response(response, path)
        if answer.get("mfaRequired"):
            path = "/bff/auth/login/mfa"
            response = await self._request("POST", path, body={
                "challengeToken": answer["challengeToken"], "code": self._totp(totp_secret)})
            user = SpotAsyncClient._parse_response(response, path)
        else:
            user = answer["user"]
        self._session_token = response.headers["X-Session-Token"]
        return user

    async def get_me(self) -> dict:
        return await self.bff_request("GET", "/bff/auth/me")
