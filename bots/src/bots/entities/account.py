import json
from dataclasses import dataclass
from pathlib import Path

__all__ = ["Account"]


@dataclass(frozen=True, slots=True)
class Account:
    email: str
    user_id: int
    api_key: str
    api_secret: str
    totp_secret: str

    @classmethod
    def load_all(cls, path: Path) -> list["Account"]:
        if not path.exists():
            raise FileNotFoundError(
                f"{path} is missing. Create the accounts first: run `bots` and pick \"Create bot accounts\", "
                "against a stack running the dev profile."
            )
        payload = json.loads(path.read_text())
        accounts = [
            cls(a["email"], int(a["userId"]), a["apiKey"], a["apiSecret"], a["totpSecret"])
            for a in payload["accounts"]
        ]
        if not accounts:
            raise ValueError(f"{path} lists no accounts")
        return accounts

    @staticmethod
    def save_all(path: Path, payload: dict, *, overwrite: bool = False) -> int:
        if path.exists() and not overwrite:
            raise FileExistsError(
                f"{path} already holds accounts, and it is the only copy of their secrets. "
                "Pass --force to replace it."
            )
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(payload, indent=2) + "\n")
        path.chmod(0o600)
        return len(payload["accounts"])
