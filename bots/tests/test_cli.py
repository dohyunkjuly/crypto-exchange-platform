import pytest

from bots.cli_main import BotsCli

CONFIG = ('[spot]\napi_url = "http://api"\ndev_url = "http://dev"\n'
          '[accounts]\nfile = "{file}"\ncount = 4\n'
          '[trade_replay]\n# how deep the book is\nresting_orders_per_side = 150\n'
          'trade_notional_min = "10"\ntrade_notional_max = "100"\nsymbols = ["BTCUSDT"]\n')


class Person:
    def __init__(self, *answers):
        self.answers = list(answers)

    def ask(self, question):
        if not self.answers:
            raise EOFError
        return self.answers.pop(0)

    def say(self, line):
        pass


@pytest.fixture
def program(tmp_path):
    def make(*answers):
        config = tmp_path / "bots.toml"
        config.write_text(CONFIG.format(file=tmp_path / "accounts.json"))
        person = Person(*answers)
        cli = BotsCli(config, ask=person.ask, say=person.say)
        cli._accounts_listed = []
        cli._working_accounts = 0
        return cli

    return make


class TestSettings:
    async def test_a_changed_value_is_saved_to_the_file_with_its_comments_kept(self, program):
        cli = program("2", "20", "b")
        await cli.change_settings()

        text = cli.settings.config_file.read_text()
        assert "resting_orders_per_side = 20" in text and "# how deep the book is" in text
        assert cli.settings.controller("trade_replay")["resting_orders_per_side"] == 20

    async def test_a_range_upside_down_is_refused_and_nothing_is_written(self, program):
        cli = program("4", "500", "5", "b")
        before = cli.settings.config_file.read_text()
        await cli.change_settings()

        assert cli.settings.config_file.read_text() == before
