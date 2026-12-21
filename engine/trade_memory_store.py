"""Durable SQLite storage for completed trade outcomes.

The database belongs in private application storage. Never commit a user's
trade journal or broker credentials to the source repository.
"""
from __future__ import annotations

import json
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator, Mapping

from .trade_memory import MemoryAssessment, Outcome, TradeMemory


class SQLiteTradeMemory:
    """Persistent, local outcome store backed by SQLite.

    A fresh TradeMemory is loaded for every read/assessment so separate app
    processes do not rely on a stale in-memory cache. Writes are transactional
    and setup_id is protected by a database primary key.
    """

    def __init__(self, database_path: str | Path) -> None:
        self.database_path = str(database_path)
        if self.database_path == ":memory:":
            raise ValueError("SQLiteTradeMemory requires a persistent file path")
        Path(self.database_path).parent.mkdir(parents=True, exist_ok=True)
        with self._session() as connection:
            connection.execute(
                """
                CREATE TABLE IF NOT EXISTS trade_outcomes (
                    setup_id TEXT PRIMARY KEY NOT NULL,
                    realized_r REAL NOT NULL,
                    features_json TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """
            )

    def _connect(self) -> sqlite3.Connection:
        connection = sqlite3.connect(self.database_path, timeout=10.0)
        connection.row_factory = sqlite3.Row
        return connection

    @contextmanager
    def _session(self) -> Iterator[sqlite3.Connection]:
        connection = self._connect()
        try:
            yield connection
            connection.commit()
        except Exception:
            connection.rollback()
            raise
        finally:
            connection.close()

    def add(self, outcome: Outcome) -> None:
        outcome.validate()
        payload = json.dumps(
            outcome.features, sort_keys=True, separators=(",", ":"), allow_nan=False
        )
        try:
            with self._session() as connection:
                connection.execute(
                    """
                    INSERT INTO trade_outcomes (setup_id, realized_r, features_json)
                    VALUES (?, ?, ?)
                    """,
                    (outcome.setup_id, outcome.realized_r, payload),
                )
        except sqlite3.IntegrityError as exc:
            raise ValueError("setup_id already exists") from exc

    def _load(self) -> TradeMemory:
        with self._session() as connection:
            rows = connection.execute(
                """
                SELECT setup_id, realized_r, features_json
                FROM trade_outcomes ORDER BY created_at, rowid
                """
            ).fetchall()

        outcomes: list[Outcome] = []
        try:
            for row in rows:
                features = json.loads(row["features_json"])
                if not isinstance(features, dict):
                    raise ValueError("stored features must be a JSON object")
                outcome = Outcome(
                    features={str(key): float(value) for key, value in features.items()},
                    realized_r=float(row["realized_r"]),
                    setup_id=str(row["setup_id"]),
                )
                outcome.validate()
                outcomes.append(outcome)
        except (KeyError, TypeError, json.JSONDecodeError) as exc:
            raise ValueError("trade memory database contains an invalid record") from exc
        return TradeMemory(outcomes)

    @property
    def outcomes(self) -> tuple[Outcome, ...]:
        return self._load().outcomes

    def assess(
        self,
        features: Mapping[str, float],
        *,
        k: int = 10,
        min_samples: int = 8,
        max_distance: float = 0.20,
        loss_rate_to_block: float = 0.75,
    ) -> MemoryAssessment:
        return self._load().assess(
            features,
            k=k,
            min_samples=min_samples,
            max_distance=max_distance,
            loss_rate_to_block=loss_rate_to_block,
        )
