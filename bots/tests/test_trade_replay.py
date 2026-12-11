import random

import pytest

from bots.controllers.trade_replay_controller import SimulatorConfig
from bots.controllers.trade_replay_controller import (
    TradeReplayController as Controller,
)
from bots.entities.balance import Balance
from bots.entities.market import Market
from bots.entities.order import Order, OrderStatus, Side, TimeInForce
from bots.utils.money import D

MARKET = Market.from_api({
    "symbol": "BTCUSDT", "baseAsset": "BTC", "quoteAsset": "USDT", "status": "TRADING",
    "priceTick": "0.01", "qtyStep": "0.00001", "minQty": "0.00001", "maxQty": "9000",
    "minNotional": "10", "maxNotional": "10000000", "marketMinQty": "0.0002", "marketMaxQty": "100",
    "minQuoteQty": "10", "maxQuoteQty": "10000000", "marketOrdersEnabled": True, "stopOrdersEnabled": True})
CONFIG = SimulatorConfig()
PRICE = D("80000")


def resting(order_id, side, price, held_since=0.0):
    return Order(order_id, "BTCUSDT", side, D(price), D("0.001"), OrderStatus.NEW, held_since)


def listed(order_id, side="BUY", price="100", remaining="1", status="NEW", symbol="BTCUSDT"):
    return {"orderId": order_id, "symbol": symbol, "side": side, "price": price,
            "remainingQuantity": remaining, "status": status}


def order_frame(order_id, status, *, remaining=None, full=None):
    return {"type": "orderUpdate", "data": {"orderId": order_id, "status": status,
                                            "remainingQuantity": remaining, "order": full}}


def balance_frame(asset, free, locked, version):
    return {"type": "balanceChanged",
            "data": {"asset": asset, "free": free, "locked": locked, "version": version}}


class FakeSpot:
    calls: list = []

    def __init__(self, name):
        self.name = name
        self.open_orders: list = []
        self.balances: list = []
        self.cancelled: list = []

    async def create_order(self, symbol, side, order_type, *, quantity, price, time_in_force):
        FakeSpot.calls.append((self.name, side, time_in_force, price))
        return {"orderId": f"{self.name}-{len(FakeSpot.calls)}", "status": "NEW"}

    async def cancel_order(self, order_id):
        self.cancelled.append(order_id)

    async def get_open_orders(self, symbol=None):
        return list(self.open_orders)

    async def get_balances(self):
        return list(self.balances)


def controller(bids_base="1", asks_base="1", **config):
    FakeSpot.calls = []
    bids, asks = FakeSpot("bids"), FakeSpot("asks")
    made = Controller("BTCUSDT", bids, asks, feed=None, config=SimulatorConfig(**config))
    made._market, made._price = MARKET, PRICE
    for account, base in ((bids, bids_base), (asks, asks_base)):
        made._balances[account] = {"BTC": Balance("BTC", D(base), D("0"), 1),
                                   "USDT": Balance("USDT", D("80000"), D("0"), 1)}
    return made, bids, asks


def hold(made, account, *orders):
    made._orders[account] = {order.order_id: order for order in orders}


class TestSimulatorConfig:
    TABLE = {"order_notional": "200", "trade_notional_min": "10", "replay_every_trade": False,
             "trade_interval_seconds": "2.5", "symbols": ["BTCUSDT", "ETHUSDT"],
             "BTCUSDT": {"order_notional": "500", "trade_notional_max": "300"}}

    def test_a_markets_own_table_covers_the_shared_one_and_only_where_it_says(self):
        btc = SimulatorConfig.from_table(self.TABLE, "BTCUSDT")
        assert (btc.order_notional, btc.trade_notional_min, btc.trade_notional_max) == (
            D("500"), D("10"), D("300"))

class TestReplayOrder:
    def test_the_feeds_m_means_the_buyer_made_so_the_taker_sold(self):
        rng = random.Random(1)
        buyer_made = Controller._replay_order({"p": "80000", "q": "1", "m": True}, MARKET, CONFIG, rng)
        seller_made = Controller._replay_order({"p": "80000", "q": "1", "m": False}, MARKET, CONFIG, rng)
        assert (buyer_made[0], seller_made[0]) == (Side.SELL, Side.BUY)

    def test_the_size_is_ours_not_the_feeds_small_and_always_a_legal_order(self):
        rng = random.Random(3)
        for _ in range(300):
            _, price, quantity = Controller._replay_order({"p": "80000", "q": "5000", "m": False}, MARKET,
                                                          CONFIG, rng)
            assert CONFIG.trade_notional_min - 1 <= price * quantity <= CONFIG.trade_notional_max
            assert MARKET.check(price, quantity) is None


class TestRandomRestingOrder:
    def orders(self, side, n=500):
        rng = random.Random(7)
        return [Controller._random_resting_order(side, PRICE, MARKET, CONFIG, rng) for _ in range(n)]

    def test_bids_rest_below_the_price_and_asks_above_it_never_across(self):
        assert all(price < PRICE for price, _ in self.orders(Side.BUY))
        assert all(price > PRICE for price, _ in self.orders(Side.SELL))

    def test_every_one_is_an_order_the_exchange_would_accept(self):
        for price, quantity in self.orders(Side.BUY) + self.orders(Side.SELL):
            assert MARKET.check(price, quantity) is None

class TestOverlapping:
    ORDERS = [resting("bid-far", Side.BUY, "79000"), resting("bid-at", Side.BUY, "79990"),
              resting("bid-through", Side.BUY, "79995"), resting("ask-far", Side.SELL, "81000"),
              resting("ask-through", Side.SELL, "79980")]

    def test_the_price_fell_onto_bids_at_or_above_it_and_onto_no_bid_below(self):
        crossed = [o.order_id for o in Controller._overlapping(self.ORDERS, D("79990")) if o.side == Side.BUY]
        assert crossed == ["bid-at", "bid-through"]

    def test_a_price_inside_the_spread_overlaps_nothing(self):
        inside = [resting("b", Side.BUY, "79000"), resting("a", Side.SELL, "81000")]
        assert Controller._overlapping(inside, PRICE) == []


class TestAccountState:
    async def test_a_resync_forgets_what_the_exchange_no_longer_lists(self):
        made, bids, _ = controller()
        hold(made, bids, resting("a", Side.BUY, "100"), resting("b", Side.BUY, "100"))
        bids.open_orders = [listed("b")]
        await made._resync(bids)

        assert [o.order_id for o in made._open_orders(bids)] == ["b"]

    async def test_a_fill_carries_no_order_only_what_is_left(self):
        made, bids, _ = controller()
        hold(made, bids, resting("a", Side.BUY, "100"))
        await made._on_user_frame(bids, order_frame("a", "PARTIALLY_FILLED", remaining="0.0004"))

        assert made._open_orders(bids)[0].remaining == D("0.0004")

    @pytest.mark.parametrize("status", ["FILLED", "CANCELED", "EXPIRED", "REJECTED"])
    async def test_an_order_that_has_ended_is_no_longer_open(self, status):
        made, bids, _ = controller()
        hold(made, bids, resting("a", Side.BUY, "100"))
        await made._on_user_frame(bids, order_frame("a", status))

        assert made._open_orders(bids) == []

    async def test_a_fill_that_beat_the_202_does_not_leave_the_order_held_as_open(self):
        made, bids, _ = controller()
        await made._on_user_frame(bids, order_frame("bids-1", "FILLED"))
        await made._place(bids, Side.BUY, D("100"), D("1"), TimeInForce.GTC)

        assert made._open_orders(bids) == []

    async def test_the_snapshot_says_available_the_frame_says_free_and_an_older_frame_is_dropped(self):
        made, bids, _ = controller()
        bids.balances = [{"asset": "USDT", "available": "900", "locked": "100", "version": 5}]
        await made._resync(bids)
        assert made._total(bids, "USDT") == D("1000")

        await made._on_user_frame(bids, balance_frame("USDT", "850", "100", 6))
        await made._on_user_frame(bids, balance_frame("USDT", "1", "0", 4))
        assert made._total(bids, "USDT") == D("950")

class TestReplay:
    async def test_whoever_holds_more_of_the_base_asset_sells_it_to_the_other(self):
        made, _, _ = controller(bids_base="3", asks_base="1")
        await made._replay({"p": "80000", "q": "1", "m": False})
        assert [call[:2] for call in FakeSpot.calls] == [("bids", Side.SELL), ("asks", Side.BUY)]

        made, _, _ = controller(bids_base="1", asks_base="3")
        await made._replay({"p": "80000", "q": "1", "m": False})
        assert [call[:2] for call in FakeSpot.calls] == [("asks", Side.SELL), ("bids", Side.BUY)]

    async def test_the_maker_rests_first_and_the_feeds_side_decides_which_of_the_two_that_is(self):
        made, _, _ = controller(bids_base="1", asks_base="3")
        await made._replay({"p": "80000", "q": "1", "m": True})

        assert [call[:3] for call in FakeSpot.calls] == [
            ("bids", Side.BUY, TimeInForce.GTC), ("asks", Side.SELL, TimeInForce.IOC)]
        assert {price for *_, price in FakeSpot.calls} == {D("80000")}

    async def test_what_the_price_moved_onto_is_cancelled_before_the_trade_is_placed(self):
        made, bids, asks = controller(bids_base="1", asks_base="3")
        hold(made, bids, resting("low", Side.BUY, "79000"), resting("hit", Side.BUY, "80010"))
        hold(made, asks, resting("high", Side.SELL, "81000"))
        await made._replay({"p": "80000", "q": "1", "m": False})

        assert bids.cancelled == ["hit"] and asks.cancelled == []
