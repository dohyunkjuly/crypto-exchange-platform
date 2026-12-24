import json
import os
import re
import tomllib
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, ClassVar

from ..entities.account import Account

__all__ = ["Env", "Settings", "BOTS_DIR", "DEFAULT_CONFIG"]

BOTS_DIR = Path(__file__).resolve().parents[3]
DEFAULT_CONFIG = BOTS_DIR / "config" / "bots.toml"


class Env:
    @staticmethod
    def get_str(key: str, default: str = "") -> str:
        return os.getenv(key, default)

    @staticmethod
    def get_int(key: str, default: int = 0) -> int:
        try:
            return int(os.getenv(key, default))
        except (ValueError, TypeError):
            return default

    @staticmethod
    def get_bool(key: str, default: bool = False) -> bool:
        value = os.getenv(key)
        if value is None:
            return default
        return value.strip().lower() in ("true", "1", "yes", "y", "t")

    @staticmethod
    def get_list(key: str, separator: str = ",", default: list[str] | None = None) -> list[str]:
        value = os.getenv(key)
        if value is None:
            return default or []
        return [item.strip() for item in value.split(separator) if item.strip()]


@dataclass(frozen=True, slots=True)
class Settings:
    spot_api_url: str
    spot_dev_url: str
    feed_rest_url: str
    feed_stream_url: str
    accounts_file: Path
    copy_accounts_file: Path
    controllers: dict[str, dict[str, Any]] = field(default_factory=dict)
    accounts: dict[str, Any] = field(default_factory=dict)
    copy_trading: dict[str, Any] = field(default_factory=dict)
    config_file: Path = DEFAULT_CONFIG

    ACCOUNTS_PER_SYMBOL: ClassVar[dict[str, int]] = {"trade_replay": 2}

    @classmethod
    def load(cls, path: Path | None = None) -> "Settings":
        path = path or Path(Env.get_str("BOTS_CONFIG") or DEFAULT_CONFIG)
        raw = tomllib.loads(path.read_text()) if path.exists() else {}
        spot, feed, accounts = raw.get("spot", {}), raw.get("reference_feed", {}), raw.get("accounts", {})
        copy_trading = raw.get("copy_trading", {})

        known = {"spot", "reference_feed", "accounts", "copy_trading"}
        return cls(
            spot_api_url=Env.get_str("BOTS_SPOT_API_URL") or spot.get("api_url", "http://localhost:8080"),
            spot_dev_url=Env.get_str("BOTS_SPOT_DEV_URL") or spot.get("dev_url", "http://localhost:8081"),
            feed_rest_url=Env.get_str("BOTS_FEED_REST_URL")
            or feed.get("rest_url", "https://api.binance.com"),
            feed_stream_url=Env.get_str("BOTS_FEED_STREAM_URL")
            or feed.get("stream_url", "wss://stream.binance.com:9443"),
            accounts_file=cls._in_bots_dir(Env.get_str("BOTS_ACCOUNTS_FILE")
                                           or accounts.get("file", "config/accounts_trade.json")),
            copy_accounts_file=cls._in_bots_dir(copy_trading.get("file", "config/accounts_copy.json")),
            accounts=accounts,
            copy_trading=copy_trading,
            config_file=path,
            controllers={k: v for k, v in raw.items() if k not in known and isinstance(v, dict)},
        )

    @staticmethod
    def _in_bots_dir(file: str) -> Path:
        path = Path(file)
        return path if path.is_absolute() else BOTS_DIR / path

    def write(self, table: str, key: str, value: str | int | bool | list[str]) -> "Settings":
        written = json.dumps(value)
        lines = self.config_file.read_text().splitlines()
        inside, header = False, None
        for i, line in enumerate(lines):
            if line.startswith("["):
                inside = line.strip() == f"[{table}]"
                header = i if inside else header
            elif inside and re.match(rf"{re.escape(key)}\s*=", line):
                comment = re.search(r"\s+#.*$", line)
                lines[i] = f"{key} = {written}{comment.group(0) if comment else ''}"
                break
        else:
            if header is None:
                raise KeyError(f"[{table}] is not in {self.config_file}")
            lines.insert(header + 1, f"{key} = {written}")
        self.config_file.write_text("\n".join(lines) + "\n")
        return Settings.load(self.config_file)

    def controller(self, name: str) -> dict[str, Any]:
        return self.controllers.get(name, {})

    def accounts_for(self, controller: str, symbols: list[str]) -> dict[str, list[Account]]:
        first = 0
        for name, table in self.controllers.items():
            if name == controller:
                break
            first += self._block(name, table)
        table = self.controller(controller)
        listed, pool = table.get("symbols", []), table.get("accounts")

        everyone = Account.load_all(self.accounts_file)
        each = self.ACCOUNTS_PER_SYMBOL.get(controller, 1)
        needed = self._block(controller, table) or len(symbols) * each
        if first + needed > len(everyone):
            raise ValueError(f"[{controller}] needs accounts {first}..{first + needed - 1}, and "
                             f"{self.accounts_file} holds {len(everyone)}")
        block = everyone[first:first + needed]

        if pool:
            return dict.fromkeys(symbols, block)
        if not listed:
            return {symbol: block[i * each:(i + 1) * each] for i, symbol in enumerate(symbols)}
        unknown = [symbol for symbol in symbols if symbol not in listed]
        if unknown:
            raise ValueError(f"[{controller}] does not list {', '.join(unknown)}: add to its symbols "
                             "in the config")
        return {symbol: block[listed.index(symbol) * each:(listed.index(symbol) + 1) * each]
                for symbol in symbols}

    @classmethod
    def _block(cls, controller: str, table: dict[str, Any]) -> int:
        return int(table.get("accounts")
                   or len(table.get("symbols", [])) * cls.ACCOUNTS_PER_SYMBOL.get(controller, 1))
