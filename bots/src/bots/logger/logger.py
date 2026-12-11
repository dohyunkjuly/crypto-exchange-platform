import logging
import os
from pathlib import Path

__all__ = ["get_logger", "LOG_DIR"]

LOG_DIR = Path(os.getenv("BOTS_LOG_DIR") or Path(__file__).resolve().parents[3] / "data" / "logs")

_FORMAT = "%(asctime)s - [%(levelname)s] - %(name)s - %(message)s - %(filename)s:%(lineno)d"


def get_logger(name: str, level: int = logging.INFO) -> logging.Logger:
    logger = logging.getLogger(name)
    if logger.handlers:
        return logger

    logger.setLevel(level)
    logger.propagate = False

    LOG_DIR.mkdir(parents=True, exist_ok=True)
    formatter = logging.Formatter(_FORMAT)

    to_file = logging.FileHandler(LOG_DIR / f"{name}.log", mode="a", encoding="utf-8")
    to_file.setFormatter(formatter)
    logger.addHandler(to_file)

    to_console = logging.StreamHandler()
    to_console.setFormatter(formatter)
    logger.addHandler(to_console)
    return logger
