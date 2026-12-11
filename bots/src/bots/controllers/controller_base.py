import asyncio
import json
import traceback
from abc import ABC, abstractmethod
from collections.abc import Awaitable, Callable
from typing import Any

import websockets

from ..logger.logger import get_logger

__all__ = ["ControllerBase"]


class ControllerBase(ABC):

    tick_seconds: float = 1.0
    retry_seconds: float = 1.0

    def __init__(self, name: str):
        self.name = name
        self.logger = get_logger(name)
        self._stopping = asyncio.Event()

    @property
    def stopping(self) -> bool:
        return self._stopping.is_set()

    def stop(self) -> None:
        self._stopping.set()

    async def run(self) -> None:
        self.logger.info("%s starting", self.name)
        try:
            await self._on_start()
            await self._run()
        except asyncio.CancelledError:
            self.logger.info("%s cancelled", self.name)
        except Exception as e:
            self.logger.error("%s died: %s\n%s", self.name, e, traceback.format_exc())
        finally:
            try:
                await asyncio.shield(self._on_stop())
            except Exception as e:
                self.logger.error("%s failed to stop cleanly: %s\n%s", self.name, e, traceback.format_exc())
            self.logger.info("%s stopped", self.name)

    @abstractmethod
    async def _on_start(self) -> None:
        """Once, before anything else: read what it needs, clear what a previous run left."""

    async def _on_tick(self) -> None:  # noqa: B027 - optional: a socket-driven one overrides _run
        """One step of a timer-driven controller. Raising is logged and the next tick still runs."""

    @abstractmethod
    async def _on_stop(self) -> None:
        """Once, on the way out, however it ended. Leave nothing resting."""

    async def _run(self) -> None:
        while not self.stopping:
            try:
                await self._on_tick()
            except asyncio.CancelledError:
                raise
            except Exception as e:
                self.logger.error("%s tick failed: %s\n%s", self.name, e, traceback.format_exc())
                await self._sleep(self.retry_seconds)
            await self._sleep(self.tick_seconds)

    async def _cancel_everything(self, client, symbol: str | None = None) -> int:
        listed = await client.get_open_orders(symbol)
        if listed:
            await client.cancel_all_orders(symbol)
        return len(listed)

    async def _sleep(self, seconds: float) -> None:
        try:
            await asyncio.wait_for(self._stopping.wait(), timeout=seconds)
        except TimeoutError:
            pass

    async def _consume(self, open_ws: Callable[[], Awaitable[Any]],
                       on_message: Callable[[dict], Awaitable[None]],
                       on_connect: Callable[[], Awaitable[None]] | None = None) -> None:
        while not self.stopping:
            ws = None
            try:
                ws = await open_ws()
                if on_connect is not None:
                    await on_connect()
                stop = asyncio.create_task(self._stopping.wait())
                receive = None
                try:
                    while not self.stopping:
                        receive = asyncio.create_task(ws.recv())
                        done, _ = await asyncio.wait({receive, stop}, return_when=asyncio.FIRST_COMPLETED)
                        if receive not in done:
                            receive.cancel()
                            break
                        message = receive.result()
                        try:
                            await on_message(json.loads(message))
                        except asyncio.CancelledError:
                            raise
                        except Exception as e:
                            self.logger.error("%s could not handle a frame: %s\n%s",
                                              self.name, e, traceback.format_exc())
                finally:
                    stop.cancel()
                    if receive is not None and not receive.done():
                        receive.cancel()
            except asyncio.CancelledError:
                raise
            except websockets.ConnectionClosed:
                self.logger.info("%s socket closed; reconnecting", self.name)
            except Exception as e:
                self.logger.error("%s socket failed: %s\n%s", self.name, e, traceback.format_exc())
            finally:
                if ws is not None:
                    await ws.close()
            if not self.stopping:
                await self._sleep(self.retry_seconds)
