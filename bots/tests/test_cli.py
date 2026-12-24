import pytest

from bots.cli_main import BotsCli
from bots.entities.account import Account

CONFIG = ('[spot]\napi_url = "http://api"\ndev_url = "http://dev"\n'
          '[accounts]\nfile = "{file}"\ncount = 4\n'
          '[copy_trading]\nfile = "{copy_file}"\nfollowers = 3\n'
          '[trade_replay]\n# how deep the book is\nresting_orders_per_side = 150\n'
          'trade_notional_min = "10"\ntrade_notional_max = "100"\nsymbols = ["BTCUSDT"]\n')


class Person:
    def __init__(self, *answers):
        self.answers = list(answers)

    def ask(self, question):
        if not self.answers:
            raise EOFError
        return self.answers.pop(0)


@pytest.fixture
def program(tmp_path, monkeypatch):
    def make(*answers):
        config = tmp_path / "bots.toml"
        config.write_text(CONFIG.format(file=tmp_path / "accounts.json",
                                         copy_file=tmp_path / "accounts_copy.json"))
        person = Person(*answers)
        monkeypatch.setattr("builtins.input", person.ask)
        cli = BotsCli(config)
        return cli

    return make


class TestCopyAccounts:
    async def test_one_leader_and_its_followers_apart_from_the_trading_accounts(self, program, monkeypatch):
        asked = []

        class Web:
            async def create_dev_accounts(self, count, label, fund):
                asked.append((count, label))
                return {"password": "pw", "accounts": [
                    {"email": f"{label}-{len(asked)}-{i}@example.com", "userId": i, "apiKey": "k",
                     "apiSecret": "s", "totpSecret": "t"} for i in range(count)]}

            async def close(self):
                pass

        async def create(**options):
            return Web()

        monkeypatch.setattr("bots.cli_main.WebAsyncClient.create", create)
        cli = program("600", "y")
        await cli.create_copy_accounts()

        leader, followers = Account.load_copy(cli.settings.copy_accounts_file)
        assert asked == [(500, "copy"), (101, "copy")]
        assert leader.email == "copy-1-0@example.com"
        assert len({f.email for f in followers} - {leader.email}) == 600
        assert not cli.settings.accounts_file.exists()
