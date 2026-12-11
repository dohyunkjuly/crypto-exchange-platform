import pytest

from bots.entities.market import Market
from bots.utils.money import D, ceil_to, floor_to, fmt

PAYLOAD = {
    "symbols": [
        {
            "symbol": "BTCUSDT", "baseAsset": "BTC", "quoteAsset": "USDT", "status": "TRADING",
            "priceTick": "0.01", "qtyStep": "0.00001", "minQty": "0.00001", "maxQty": "9000",
            "minNotional": "10", "maxNotional": "1000000",
            "marketMinQty": "0.0001", "marketMaxQty": "100",
            "minQuoteQty": "10", "maxQuoteQty": "1000000",
            "baseDecimals": 8, "quoteDecimals": 2,
            "marketOrdersEnabled": True, "stopOrdersEnabled": True,
        },
    ]
}


@pytest.fixture
def btc():
    return Market.all_from_api(PAYLOAD)["BTCUSDT"]


class TestRounding:
    def test_a_buy_rounds_its_price_down_and_a_sell_rounds_up(self, btc):
        assert btc.price(D("30000.007"), side="BUY") == D("30000.00")
        assert btc.price(D("30000.007"), side="SELL") == D("30000.01")

    def test_quantity_rounds_down_so_a_bot_never_buys_more_than_it_meant_to(self, btc):
        assert btc.quantity(D("0.123456789")) == D("0.12345")

    def test_a_size_too_small_to_be_legal_is_lifted_to_the_smallest_that_is(self, btc):
        quantity = btc.quantity(D("0.00001"), price=D("30000"))
        assert quantity == D("0.00034")
        assert quantity * D("30000") >= btc.min_notional
        assert btc.check(D("30000"), quantity) is None

class TestFilters:
    @pytest.mark.parametrize(
        "price, quantity, expected",
        [
            (D("30000.00"), D("0.001"), None),
            (D("30000.005"), D("0.001"), "not a multiple"),
            (D("30000.00"), D("0.0000123"), "not a multiple"),
            (D("30000.00"), D("0.0000001"), "below"),
            (D("30000.00"), D("0.0002"), "notional"),
            (D("0"), D("0.001"), "not positive"),
        ],
    )
    def test_says_what_the_exchange_would_object_to(self, btc, price, quantity, expected):
        problem = btc.check(price, quantity)
        assert (problem is None) if expected is None else (expected in problem)

class TestMoney:
    def test_steps_round_the_way_they_say(self):
        assert floor_to(D("1.29"), D("0.1")) == D("1.2")
        assert ceil_to(D("1.21"), D("0.1")) == D("1.3")
        assert floor_to(D("-1.21"), D("0.1")) == D("-1.3")

    def test_a_zero_step_is_refused_rather_than_dividing_by_it(self):
        with pytest.raises(ValueError):
            floor_to(D("1"), D("0"))

    def test_the_wire_form_is_never_scientific_notation(self):
        assert fmt(D("0.00000001")) == "0.00000001"
        assert fmt(D("1E-8")) == "0.00000001"
        assert fmt(D("100")) == "100"
        assert fmt(D("1E+2")) == "100"
        assert fmt(D("30000.10")) == "30000.1"

