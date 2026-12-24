import asyncio
import signal
import sys
import time
import uuid
from collections import Counter
from datetime import datetime
from decimal import Decimal, InvalidOperation
from pathlib import Path

import httpx

from bots.clients.binance_client import BinanceClient
from bots.clients.spot_client import SpotApiError, SpotAsyncClient
from bots.clients.web_client import WebAsyncClient
from bots.entities.account import Account
from bots.entities.market import Market
from bots.entities.order import OrderStatus, OrderType, Side, TimeInForce
from bots.settings.settings import Settings
from bots.utils.money import D, fmt


class BotsCli:

    SIMULATOR = "trade_replay"
    NO_TICKER_YET = 6002
    UNKNOWN_KEY = 2101
    MAX_SKEW_MS = 1_000
    AT_ONCE = 32
    DEV_BATCH = 500
    SETTLED_AFTER_SECONDS = 60
    ON_THE_BOOK = (OrderStatus.NEW, OrderStatus.PARTIALLY_FILLED)

    def __init__(self, config: Path | None = None):
        self.settings = Settings.load(config)
        self.public: SpotAsyncClient | None = None
        self.web: WebAsyncClient | None = None
        self.feed: BinanceClient | None = None
        self._markets_listed: dict[str, Market] | None = None
        self._accounts_listed: list[Account] = []
        self._working_accounts = 0
        self._open_orders = 0

    async def run(self) -> int:
        self.public = await SpotAsyncClient.create(api_url=self.settings.spot_api_url)
        self.web = await WebAsyncClient.create(bff_url=self.settings.spot_dev_url)
        self.feed = await BinanceClient.create(rest_url=self.settings.feed_rest_url,
                                               stream_url=self.settings.feed_stream_url)
        actions = {"1": self.check_everything, "2": self.show_markets, "3": self.create_accounts,
                   "4": self.cancel_every_order, "5": self.run_simulator, "6": self.change_settings,
                   "7": self.create_copy_accounts}
        try:
            while True:
                await self._state_of_things()
                print()
                print("  1  Check everything (places one test order far from the price, and cancels it)")
                print("  2  Show the markets")
                print("  3  Create bot accounts")
                print("  4  Cancel every open order of the bot accounts")
                print("  5  Run the trade simulator")
                print("  6  Settings")
                print("  7  Create copy trading accounts")
                print("  q  Quit")
                choice = input("> ").strip().lower()
                if choice in ("q", "quit", "exit"):
                    return 0
                if choice in actions:
                    print()
                    await actions[choice]()
                    input("\nEnter to go back to the menu ")
        except (EOFError, KeyboardInterrupt):
            return 0
        finally:
            await asyncio.gather(self.public.close(), self.web.close(), self.feed.close())

    def _yes(self, question: str, *, default: bool) -> bool:
        answer = input(f"{question} [{'Y/n' if default else 'y/N'}] ").strip().lower()
        return default if not answer else answer in ("y", "yes")

    def _symbols(self) -> list[str]:
        return list(self.settings.controller(self.SIMULATOR).get("symbols", [])) or ["BTCUSDT"]

    async def _state_of_things(self) -> int:
        print()
        self._markets_listed, problems = await self._stack()
        if self._markets_listed is None:
            self._accounts_listed = []
            return problems
        self._accounts_listed, found = await self._accounts()
        return problems + found

    async def check_everything(self) -> None:
        problems = await self._state_of_things()
        if self._markets_listed is not None:
            await self._markets(self._markets_listed)
            if self._accounts_listed:
                problems += await self._round_trip(self._markets_listed, self._accounts_listed)
        print()
        if problems:
            print(f"FAILED: {problems} problem{'' if problems == 1 else 's'}, marked !! above")
        else:
            print("OK: everything the bots need is there and working")

    async def show_markets(self) -> None:
        if self._markets_listed is None:
            print("  !! the trading API is down, so there is nothing to show")
        else:
            await self._markets(self._markets_listed)

    async def create_accounts(self) -> None:
        table = self.settings.accounts
        count = self._number("How many accounts?", default=int(table.get("count", 150)), low=2, high=1000)
        out = self.settings.accounts_file
        held = len(Account.load_all(out)) if out.exists() else 0
        created = await self._create(count, table.get("label", "bot"), table.get("fund", "1000000"), out,
                                     f"{held} accounts, and {self._working_accounts} of them work")
        if created:
            Account.save_all(out, created, overwrite=True)
            print(f"Wrote {count} accounts to {out}")

    async def create_copy_accounts(self) -> None:
        table = self.settings.copy_trading
        followers = self._number("How many followers?", default=int(table.get("followers", 5)),
                                 low=1, high=1000)
        out = self.settings.copy_accounts_file
        held = 1 + len(Account.load_copy(out)[1]) if out.exists() else 0
        created = await self._create(1 + followers, table.get("label", "copy"), table.get("fund", "100000"),
                                     out, f"{held} accounts")
        if not created:
            return

        leader, *theirs = created["accounts"]
        Account.save_all(out, {"password": created["password"], "leader": leader, "followers": theirs},
                         overwrite=True)
        print(f"Wrote one leader and {followers} followers to {out}")
        self.settings = self.settings.write("copy_trading", "followers", followers)

    async def _create(self, count: int, label: str, fund: str, out: Path, held: str) -> dict | None:
        if out.exists():
            print(f"{out.name} already holds {held}.")
            print(f"Creating new ones adds {count} more users to the database and replaces that file.")
            print("The old accounts stay in the database, but their API secrets are in that file and")
            print("nowhere else: once it is replaced, nothing can trade as them again.")
            if not self._yes(f"Replace them with {count} new accounts?", default=False):
                print("Nothing was changed.")
                return None
        elif not self._yes(f"Create {count} accounts, each funded with {self._money(fund)} of every asset?",
                           default=True):
            return None

        slow = await WebAsyncClient.create(bff_url=self.settings.spot_dev_url, request_timeout=300.0)
        try:
            print(f"Creating {count} accounts...")
            created = {"password": "", "accounts": []}
            while len(created["accounts"]) < count:
                batch = await slow.create_dev_accounts(
                    min(self.DEV_BATCH, count - len(created["accounts"])), label, fund)
                created["password"] = batch["password"]
                created["accounts"] += batch["accounts"]
        except (SpotApiError, httpx.HTTPError) as e:
            print(f"  !! could not create accounts: {self._short(e)}")
            print("It needs the local stack, dev profile included: docker compose --profile full up -d")
            return None
        finally:
            await slow.close()
        return created

    async def cancel_every_order(self) -> None:
        if not self._open_orders:
            print("No bot account has an open order.")
            return
        print(f"The bot accounts have {self._open_orders} open orders.")
        print("If the simulator is running it will put its orders straight back, so stop it first.")
        if not self._yes(f"Cancel all {self._open_orders}?", default=False):
            print("Nothing was changed.")
            return
        at_once = asyncio.Semaphore(self.AT_ONCE)
        cancelled = await asyncio.gather(*(self._cancel_all_of(a, at_once) for a in self._accounts_listed))
        print(f"Asked the exchange to cancel the orders of {sum(cancelled)} accounts.")

    async def _cancel_all_of(self, account: Account, at_once: asyncio.Semaphore) -> bool:
        async with at_once:
            client = await SpotAsyncClient.create(account.api_key, account.api_secret,
                                                  api_url=self.settings.spot_api_url)
            try:
                if not await client.get_open_orders():
                    return False
                await client.cancel_all_orders()
                return True
            except (SpotApiError, httpx.HTTPError) as e:
                print(f"  !! {account.email}: {self._short(e)}")
                return False
            finally:
                await client.close()

    async def run_simulator(self) -> None:
        listed = self._symbols()
        print("It replays the reference feed onto our markets, between two bot accounts a market, over")
        resting = self.settings.controller(self.SIMULATOR).get("resting_orders_per_side", 150)
        print(f"a book of {resting} orders a side that it keeps around the price.")
        print(f"Markets in the settings: {', '.join(listed)}")
        answer = input("Which markets? Enter for all of them, or name some (BTCUSDT,ETHUSDT): ")
        answer = answer.strip().upper()
        symbols = [x.strip() for x in answer.split(",") if x.strip()] or listed
        unknown = [x for x in symbols if x not in listed]
        if unknown:
            print(f"  !! {', '.join(unknown)}: not in the settings. Add a market there first (6), "
                  "so it gets accounts.")
            return
        print("Starting. Ctrl-C stops it, cancels what it has resting, and comes back here.\n")
        ours = signal.signal(signal.SIGINT, signal.SIG_IGN)
        try:
            simulator = await asyncio.create_subprocess_exec(
                sys.executable, "-m", "bots.trade_replay_main",
                "--symbols", ",".join(symbols), "--config", str(self.settings.config_file))
            await simulator.wait()
        finally:
            signal.signal(signal.SIGINT, ours)

    async def change_settings(self) -> None:
        while True:
            value = self.settings.controller(self.SIMULATOR).get
            print(f"The trade simulator ({self.settings.config_file})")
            when = ("on every print" if value("replay_every_trade", True)
                    else f"every {value('trade_interval_seconds', '1')} s at the price then")
            print(f"  1  Markets                     {', '.join(self._symbols())}")
            print(f"  2  Orders kept on each side    {value('resting_orders_per_side', 150)}")
            print(f"  3  A resting order's size      about {value('order_notional', '200')} "
                  "of the quote asset")
            print(f"  4  A replayed trade's size     {value('trade_notional_min', '10')} to "
                  f"{value('trade_notional_max', '100')} of the quote asset")
            print(f"  5  How far from the price      {value('liquidity_min_bps', '5')} to "
                  f"{value('liquidity_max_bps', '300')} bps")
            print(f"  6  When to trade               {when}")
            print(f"  A market's own sizes go under [{self.SIMULATOR}.SYMBOL] in the file.")
            print("  b  Back")
            choice = input("> ").strip().lower()
            if choice in ("b", "", "q"):
                return
            if choice == "1":
                self._set_markets()
            elif choice == "2":
                self._set("resting_orders_per_side",
                          self._number("Orders on each side?", default=150, low=1, high=180))
            elif choice == "3":
                self._set("order_notional", self._amount("Typical size, in the quote asset?"))
            elif choice == "4":
                self._set_range("trade_notional_min", "trade_notional_max", "trade size, in the quote asset")
            elif choice == "5":
                self._set_range("liquidity_min_bps", "liquidity_max_bps", "distance from the price, in bps")
            elif choice == "6":
                self._set_when_to_trade()
            print()

    def _set(self, key: str, value) -> None:
        if value is not None:
            self.settings = self.settings.write(self.SIMULATOR, key, value)
            print("Saved. The simulator reads it the next time it starts.")

    def _set_markets(self) -> None:
        known = sorted(self._markets_listed or {})
        if known:
            print(f"The exchange trades: {', '.join(known)}")
        print(f"Each market takes two bot accounts; there are {len(self._accounts_listed)}.")
        answer = input("Markets, separated by commas: ").strip().upper()
        symbols = [x.strip() for x in answer.split(",") if x.strip()]
        unknown = [x for x in symbols if known and x not in known]
        if not symbols or unknown:
            why = f"{', '.join(unknown)} is not traded here" if unknown else "none given"
            print(f"  !! not changed: {why}")
        elif self._accounts_listed and len(symbols) * 2 > len(self._accounts_listed):
            print(f"  !! not changed: {len(symbols)} markets need {len(symbols) * 2} accounts")
        else:
            self._set("symbols", symbols)

    def _set_when_to_trade(self) -> None:
        if self._yes("Trade on every print?", default=True):
            self._set("replay_every_trade", True)
            return
        seconds = self._amount("Seconds between trades?")
        if seconds is None:
            print("  !! not changed: seconds has to be a number above zero")
            return
        self._set("replay_every_trade", False)
        self._set("trade_interval_seconds", seconds)

    def _set_range(self, low_key: str, high_key: str, what: str) -> None:
        low, high = self._amount(f"Smallest {what}?"), self._amount(f"Largest {what}?")
        if low is None or high is None or D(low) > D(high):
            print("  !! not changed: the smallest has to be a number no larger than the largest")
            return
        self._set(low_key, low)
        self._set(high_key, high)

    def _number(self, question: str, *, default: int, low: int, high: int) -> int:
        answer = input(f"{question} Enter for {default}: ").strip()
        if answer.isdigit() and low <= int(answer) <= high:
            return int(answer)
        if answer:
            print(f"Not a number from {low} to {high}; using {default}.")
        return default

    def _amount(self, question: str) -> str | None:
        answer = input(f"{question} ").strip()
        try:
            return answer if D(answer) > 0 else None
        except (InvalidOperation, ValueError):
            return None

    async def _stack(self) -> tuple[dict[str, Market] | None, int]:
        problems, markets = 0, None
        try:
            server_time = (await self.public.get_server_time())["serverTime"]
            skew = SpotAsyncClient._get_timestamp() - self._to_ms(server_time)
            markets = Market.all_from_api(await self.public.get_markets_info())
            print(f"trading API {self.settings.spot_api_url}: up, clock {skew:+d} ms")
            if abs(skew) > self.MAX_SKEW_MS:
                print(f"  !! clock is {skew:+d} ms from the server's: signed requests will be refused (2103)")
                problems += 1
        except (httpx.HTTPError, SpotApiError) as e:
            print(f"  !! trading API {self.settings.spot_api_url}: DOWN ({self._short(e)})")
            problems += 1

        try:
            await self.web.dev_request("POST", "/dev/accounts",
                                       body={"count": 0, "label": "probe", "fund": "1"})
            state = "up"
        except SpotApiError as e:
            state = "absent" if e.status == 404 else "up"
        except httpx.HTTPError as e:
            state = f"DOWN ({self._short(e)})"
        print(f"dev endpoints {self.settings.spot_dev_url}/dev: {state}")

        try:
            await self.feed.get_ticker_price("BTCUSDT")
            print(f"feed {self.settings.feed_rest_url}: up")
        except httpx.HTTPError as e:
            print(f"  !! feed {self.settings.feed_rest_url}: DOWN ({self._short(e)})")
            problems += 1
        return markets, problems

    async def _markets(self, markets: dict[str, Market]) -> None:
        print(f"markets: {len(markets)} listed, {sum(m.trading for m in markets.values())} trading")

        tickers = {t["symbol"]: t for t in await self.public.get_tickers()}
        depths = dict(zip(markets, await asyncio.gather(
            *(self.public.get_depth(symbol, limit=1) for symbol in markets), return_exceptions=True),
            strict=True))
        try:
            real = {p["symbol"]: D(p["price"]) for p in await self.feed.get_ticker_price()}
        except httpx.HTTPError:
            real = {}

        for symbol in sorted(markets):
            ticker, depth, reference = tickers.get(symbol), depths[symbol], real.get(symbol)
            last = D(ticker["lastPrice"]) if ticker else None
            apart = f"{(last - reference) / reference * 100:+.2f}%" if last and reference else "--"
            bid = ask = None
            if isinstance(depth, dict):
                bid = depth["bids"][0]["price"] if depth["bids"] else None
                ask = depth["asks"][0]["price"] if depth["asks"] else None
            trades = f"{int(ticker['tradeCount']):,}" if ticker else "0"
            print(f"  {symbol:<9} {markets[symbol].status:<8} last {self._money(last):<11} "
                  f"feed {self._money(reference):<11} {apart:<8} bid {self._money(bid):<11} "
                  f"ask {self._money(ask):<11} trades {trades}")

    async def _accounts(self) -> tuple[list[Account], int]:
        try:
            accounts = Account.load_all(self.settings.accounts_file)
        except (FileNotFoundError, ValueError) as e:
            print(f"  !! accounts: none ({e})")
            return [], 1

        at_once = asyncio.Semaphore(self.AT_ONCE)
        looked = await asyncio.gather(*(self._look_at(a, at_once) for a in accounts))
        known = [x for x in looked if x["known"]]
        can_trade = sum(x["can_trade"] for x in known)
        orders = [o for x in known for o in x["orders"]]
        self._working_accounts, self._open_orders = can_trade, len(orders)

        print(f"accounts: {len(accounts)} in file, {len(known)} in database, {can_trade} can trade")
        by_status = Counter(o["status"] for o in orders)
        statuses = ", ".join(f"{status} {count}" for status, count in sorted(by_status.items()))
        print(f"open orders: {len(orders)}{f' ({statuses})' if orders else ''}")

        problems = 0
        if len(known) < len(accounts):
            print(f"  !! {len(accounts) - len(known)} accounts are not in this database")
            problems += 1
        if can_trade < len(known):
            print(f"  !! {len(known) - can_trade} accounts may not trade")
            problems += 1
        lost = await self._ghosts(orders)
        if lost:
            print(f"  !! {len(lost)} open orders are not on the book: the engine does not have them")
            problems += 1
        return accounts, problems

    async def _look_at(self, account: Account, at_once: asyncio.Semaphore) -> dict:
        async with at_once:
            client = await SpotAsyncClient.create(account.api_key, account.api_secret,
                                                  api_url=self.settings.spot_api_url)
            try:
                who, orders = await asyncio.gather(client.get_account(), client.get_open_orders())
            except (SpotApiError, httpx.HTTPError) as e:
                return {"known": not (isinstance(e, SpotApiError) and e.code == self.UNKNOWN_KEY),
                        "can_trade": False, "orders": []}
            finally:
                await client.close()
        return {"known": True, "can_trade": who["canTrade"], "orders": orders}

    async def _ghosts(self, orders: list[dict]) -> list[dict]:
        now = time.time()
        resting = [o for o in orders if o["status"] in self.ON_THE_BOOK and o.get("price")
                   and now - self._to_ms(o["createdAt"]) / 1000 > self.SETTLED_AFTER_SECONDS]
        if not resting:
            return []
        symbols = sorted({o["symbol"] for o in resting})
        books = dict(zip(symbols, await asyncio.gather(
            *(self.public.get_depth(symbol, limit=5000) for symbol in symbols)), strict=True))
        levels = {(symbol, side): {D(level["price"]) for level in book[key]}
                  for symbol, book in books.items() for side, key in (("BUY", "bids"), ("SELL", "asks"))}
        return [o for o in resting if D(o["price"]) not in levels[(o["symbol"], o["side"])]]

    async def _round_trip(self, markets: dict[str, Market], accounts: list[Account]) -> int:
        symbol, index = self._symbols()[0], 0
        market = markets.get(symbol)
        if index >= len(accounts) or market is None or not market.trading:
            print(f"  !! no test order: {symbol} is not a market that is trading")
            return 1
        account = accounts[index]
        spot = await SpotAsyncClient.create(account.api_key, account.api_secret,
                                            api_url=self.settings.spot_api_url)
        order_id, timings = None, {}
        try:
            reference = await self._reference(spot, symbol)
            price = market.price(reference / 2, side=Side.BUY)
            quantity = market.quantity(market.min_notional * 2 / price, price=price)
            illegal = market.check(price, quantity)
            if illegal:
                raise ValueError(f"could not size a legal order: {illegal}")

            started = time.perf_counter()
            client_order_id = f"check-{uuid.uuid4().hex[:16]}"
            placed = await spot.create_order(symbol, Side.BUY, OrderType.LIMIT_MAKER,
                                             quantity=quantity, price=price, time_in_force=TimeInForce.GTC,
                                             client_order_id=client_order_id)
            order_id = placed["orderId"]
            timings["place"] = self._ms(started)
            print(f"placed {order_id} as {account.email}: BUY {fmt(quantity)} @ {fmt(price)} "
                  f"(reference {fmt(reference)})")

            started = time.perf_counter()
            read = await spot.get_order(order_id)
            timings["read"] = self._ms(started)
            if read["clientOrderId"] != client_order_id:
                raise ValueError("read back a different order than was placed")
            print(f"read back: {read['status']}")

            started = time.perf_counter()
            await spot.cancel_order(order_id)
            status = await self._await_closed(spot, order_id)
            timings["cancel"] = self._ms(started)
            order_id = None
            print(f"cancelled: {status}")
            if status != OrderStatus.CANCELED:
                raise ValueError(f"the order ended {status}, not CANCELED")

            latency = "  ".join(f"{step} {ms:.0f}" for step, ms in timings.items())
            print(f"latency ms: {latency}")
            return 0
        except (SpotApiError, ValueError, httpx.HTTPError) as e:
            print(f"  !! test order failed: {self._short(e)}")
            return 1
        finally:
            if order_id is not None:
                try:
                    await spot.cancel_order(order_id)
                except (SpotApiError, httpx.HTTPError):
                    pass
            await spot.close()

    async def _reference(self, spot: SpotAsyncClient, symbol: str) -> Decimal:
        try:
            return D((await spot.get_ticker(symbol))["lastPrice"])
        except SpotApiError as e:
            if e.code != self.NO_TICKER_YET:
                raise
        return D((await self.feed.get_ticker_price(symbol))["price"])

    async def _await_closed(self, spot: SpotAsyncClient, order_id: str, seconds: float = 5.0) -> str:
        deadline = time.monotonic() + seconds
        while True:
            status = (await spot.get_order(order_id))["status"]
            if not OrderStatus(status).is_open or time.monotonic() >= deadline:
                return status
            await asyncio.sleep(0.1)

    @staticmethod
    def _to_ms(instant: str) -> int:
        head, _, fraction = instant.rstrip("Z").partition(".")
        return int(datetime.fromisoformat(f"{head}.{(fraction + '000000')[:6]}+00:00").timestamp() * 1000)

    @staticmethod
    def _money(value) -> str:
        if value is None:
            return "--"
        text = f"{D(value):,f}"
        return text.rstrip("0").rstrip(".") if "." in text else text

    @staticmethod
    def _ms(started: float) -> float:
        return (time.perf_counter() - started) * 1000

    @staticmethod
    def _short(error: Exception) -> str:
        if isinstance(error, SpotApiError):
            return f"code {error.code}: {error.message}" if error.code else f"HTTP {error.status}"
        return str(error) or error.__class__.__name__


def main() -> int:
    return asyncio.run(BotsCli().run())


if __name__ == "__main__":
    sys.exit(main())
