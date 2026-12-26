import asyncio
import signal
import sys
import time
import tomllib
import uuid
from collections import Counter
from datetime import datetime
from decimal import Decimal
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
    NO_TICKER_YET = 30002
    UNKNOWN_KEY = 10101
    MAX_SKEW_MS = 1_000
    AT_ONCE = 32
    LISTED = 10
    DEV_BATCH = 500
    SETTLED_AFTER_SECONDS = 60
    ON_THE_BOOK = (OrderStatus.NEW, OrderStatus.PARTIALLY_FILLED)

    def __init__(self, config: Path | None = None):
        self.settings = Settings.load(config)
        self.public: SpotAsyncClient | None = None
        self.web: WebAsyncClient | None = None
        self.feed: BinanceClient | None = None

    async def run(self) -> int:
        self.public = await SpotAsyncClient.create(api_url=self.settings.spot_api_url)
        self.web = await WebAsyncClient.create(bff_url=self.settings.spot_dev_url)
        self.feed = await BinanceClient.create()
        actions = {"1": self.check_status, "2": self.show_markets, "3": self.create_accounts,
                   "4": self.create_copy_accounts, "5": self.show_settings, "6": self.run_simulator,
                   "7": self.cancel_every_order}
        try:
            await self._state_of_things()
            while True:
                print()
                print("  1  Check status")
                print("  2  View market")
                print("  3  Create trade simulation accounts")
                print("  4  Create copy trading accounts")
                print("  5  View settings")
                print("  6  Run the trade simulator")
                print("  7  Cancel open orders for trade accounts")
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

    async def _state_of_things(self) -> tuple[dict[str, Market] | None, list[Account], int]:
        markets, problems = await self._stack()
        if markets is None:
            return None, [], problems
        accounts, found = await self._accounts()
        return markets, accounts, problems + found

    async def check_status(self) -> None:
        markets, accounts, problems = await self._state_of_things()
        if markets is not None and accounts:
            problems += await self._round_trip(markets, accounts)
        print()
        if problems:
            print(f"FAILED: {problems} problem{'' if problems == 1 else 's'}")
        else:
            print("OK: everything the bots need is there and working")

    async def show_markets(self) -> None:
        try:
            await self._markets(Market.all_from_api(await self.public.get_markets_info()))
        except (httpx.HTTPError, SpotApiError):
            print(f"!! exchange is down: {self.settings.spot_api_url}")

    async def create_accounts(self) -> None:
        table = self.settings.accounts
        count = self._number("How many accounts?", default=int(table.get("count", 150)), low=2, high=1000)
        out = self.settings.accounts_file
        held = len(Account.load_all(out)) if out.exists() else 0
        created = await self._create(count, table.get("label", "bot"), table.get("fund", "1000000"), out,
                                     f"{held} accounts")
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
            print(f"!! could not create accounts: {self._short(e)}")
            print("It needs the local stack, dev profile included: docker compose --profile full up -d")
            return None
        finally:
            await slow.close()
        return created

    async def cancel_every_order(self) -> None:
        try:
            accounts = Account.load_all(self.settings.accounts_file)
        except (FileNotFoundError, ValueError):
            print(f"!! no trading accounts: {self.settings.accounts_file} is missing")
            return
        print("If the simulator is running it will put its orders straight back, so stop it first.")
        if not self._yes(f"Cancel every open order of the {len(accounts)} trade accounts?", default=False):
            print("Nothing was changed.")
            return
        at_once = asyncio.Semaphore(self.AT_ONCE)
        cancelled = await asyncio.gather(*(self._cancel_all_of(a, at_once) for a in accounts))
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
                print(f"!! {account.email}: {self._short(e)}")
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
            print(f"!! {', '.join(unknown)}: not in the settings")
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

    async def show_settings(self) -> None:
        self._print_table(tomllib.loads(self.settings.config_file.read_text()))

    def _print_table(self, table: dict, prefix: str = "") -> None:
        for name, value in table.items():
            if isinstance(value, list):
                print(f"  {name}: {', '.join(value)}")
            elif not isinstance(value, dict):
                print(f"  {name}: {str(value).lower() if isinstance(value, bool) else value}")
        for name, value in table.items():
            if isinstance(value, dict):
                print(f"\n{prefix}{name}")
                self._print_table(value, prefix=f"{prefix}{name}.")

    def _number(self, question: str, *, default: int, low: int, high: int) -> int:
        answer = input(f"{question} Enter for {default}: ").strip()
        if answer.isdigit() and low <= int(answer) <= high:
            return int(answer)
        if answer:
            print(f"Not a number from {low} to {high}; using {default}.")
        return default

    async def _stack(self) -> tuple[dict[str, Market] | None, int]:
        problems, markets = 0, None
        try:
            server_time = (await self.public.get_server_time())["serverTime"]
            skew = SpotAsyncClient._get_timestamp() - self._to_ms(server_time)
            markets = Market.all_from_api(await self.public.get_markets_info())
            print(f"trading API {self.settings.spot_api_url}: up")
            print(f"trading API clock {skew:+d} ms")
            if abs(skew) > self.MAX_SKEW_MS:
                print(f"!! your clock is {abs(skew)} ms off the exchange's")
                problems += 1
        except (httpx.HTTPError, SpotApiError):
            print(f"!! exchange is down: {self.settings.spot_api_url}")
            problems += 1

        try:
            await self.web.dev_request("POST", "/dev/accounts",
                                       body={"count": 0, "label": "probe", "fund": "1"})
            dev = "up"
        except SpotApiError as e:
            dev = "absent" if e.status == 404 else "up"
        except httpx.HTTPError:
            dev = "down"
        if dev == "up":
            print(f"dev endpoints {self.settings.spot_dev_url}/dev: up")
        elif dev == "absent":
            print(f"!! exchange is not running the dev profile: {self.settings.spot_dev_url}/dev")
        else:
            print(f"!! dev endpoints are down: {self.settings.spot_dev_url}/dev")

        try:
            await self.feed.get_ticker_price("BTCUSDT")
            print(f"feed {BinanceClient.REST_URL}: up")
        except httpx.HTTPError:
            print("!! binance is not reachable:")
            print(f"   {BinanceClient.REST_URL}")
            print(f"   {BinanceClient.STREAM_URL}")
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
        except (FileNotFoundError, ValueError):
            print(f"!! no trading accounts: {self.settings.accounts_file} is missing")
            return [], 1

        at_once = asyncio.Semaphore(self.AT_ONCE)
        looked = await asyncio.gather(*(self._look_at(a, at_once) for a in accounts))
        known = [x for x in looked if x["known"]]
        blocked = [x["email"] for x in known if not x["can_trade"]]
        can_trade = len(known) - len(blocked)
        orders = [o for x in known for o in x["orders"]]

        if can_trade == len(accounts):
            print(f"accounts: {len(accounts)} all good to go")
        else:
            print(f"accounts: {len(accounts)} in file, {len(known)} in database, {can_trade} can trade")
        by_status = Counter(o["status"] for o in orders)
        statuses = ", ".join(f"{status} {count}" for status, count in sorted(by_status.items()))
        print(f"open orders: {len(orders)}{f' ({statuses})' if orders else ''}")

        problems = 0
        if len(known) < len(accounts):
            print(f"!! {len(accounts) - len(known)} trading accounts are not in this database")
            problems += 1
        if blocked:
            print(f"!! {len(blocked)} trading accounts cannot trade:")
            self._first_few(blocked)
            problems += 1
        lost = await self._ghosts(orders)
        if lost:
            print(f"!! {len(lost)} orders are open in the database, but the matching engine does not "
                  "have them:")
            self._first_few([f"{o['orderId']}  {o['symbol']}  {o['side']:<4}  {o['price']}  {o['email']}"
                             for o in lost])
            problems += 1
        return accounts, problems

    def _first_few(self, lines: list[str]) -> None:
        for line in lines[:self.LISTED]:
            print(f"   {line}")
        if len(lines) > self.LISTED:
            print(f"   ... and {len(lines) - self.LISTED} more")

    async def _look_at(self, account: Account, at_once: asyncio.Semaphore) -> dict:
        async with at_once:
            client = await SpotAsyncClient.create(account.api_key, account.api_secret,
                                                  api_url=self.settings.spot_api_url)
            try:
                who, orders = await asyncio.gather(client.get_account(), client.get_open_orders())
            except (SpotApiError, httpx.HTTPError) as e:
                return {"known": not (isinstance(e, SpotApiError) and e.code == self.UNKNOWN_KEY),
                        "email": account.email, "can_trade": False, "orders": []}
            finally:
                await client.close()
        return {"known": True, "email": account.email, "can_trade": who["canTrade"],
                "orders": [{**o, "email": account.email} for o in orders]}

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
            print(f"!! no test order: {symbol} is not a market that is trading")
            return 1
        account = accounts[index]
        spot = await SpotAsyncClient.create(account.api_key, account.api_secret,
                                            api_url=self.settings.spot_api_url)
        order_id = None
        try:
            reference = await self._reference(spot, symbol)
            price = market.price(reference / 2, side=Side.BUY)
            quantity = market.quantity(market.min_notional * 2 / price, price=price)
            illegal = market.check(price, quantity)
            if illegal:
                raise ValueError(f"could not size a legal order: {illegal}")

            print("placing order for testing...")
            placed = await spot.create_order(symbol, Side.BUY, OrderType.LIMIT_MAKER,
                                             quantity=quantity, price=price, time_in_force=TimeInForce.GTC,
                                             client_order_id=f"check-{uuid.uuid4().hex[:16]}")
            order_id = placed["orderId"]
            order = f"{order_id}  {symbol}  BUY  {fmt(price)}  {account.email}"

            print("cancelling order for testing...")
            await spot.cancel_order(order_id)
            status = await self._await_closed(spot, order_id)
            order_id = None
            if status != OrderStatus.CANCELED:
                print("!! order round trip failed due to cancellation failure:")
                print(f"   {order}")
                return 1
            print("order round trip completed successfully:")
            print(f"   {order}")
            return 0
        except (SpotApiError, ValueError, httpx.HTTPError) as e:
            print(f"!! test order failed: {self._short(e)}")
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
    def _short(error: Exception) -> str:
        if isinstance(error, SpotApiError):
            return f"code {error.code}: {error.message}" if error.code else f"HTTP {error.status}"
        return str(error) or error.__class__.__name__


def main() -> int:
    return asyncio.run(BotsCli().run())


if __name__ == "__main__":
    sys.exit(main())
