"""Timezone-safe issue and expiry timestamps for trading signals."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError


@dataclass(frozen=True)
class SignalTiming:
    issued_at_utc: datetime
    expires_at_utc: datetime
    timezone_name: str

    @property
    def issued_at_local(self) -> datetime:
        return self.issued_at_utc.astimezone(ZoneInfo(self.timezone_name))

    @property
    def expires_at_local(self) -> datetime:
        return self.expires_at_utc.astimezone(ZoneInfo(self.timezone_name))

    def remaining_seconds(self, *, now: datetime | None = None) -> int:
        current = now or datetime.now(timezone.utc)
        if current.tzinfo is None or current.utcoffset() is None:
            raise ValueError("now must be timezone-aware")
        return max(0, int((self.expires_at_utc - current.astimezone(timezone.utc)).total_seconds()))

    def status(self, *, now: datetime | None = None, invalidated: bool = False) -> str:
        if invalidated:
            return "INVALIDATED"
        return "EXPIRED" if self.remaining_seconds(now=now) == 0 else "ACTIVE"


def create_signal_timing(
    *,
    validity_minutes: int,
    issued_at: datetime | None = None,
    timezone_name: str = "Europe/Istanbul",
) -> SignalTiming:
    """Create immutable UTC issue/expiry instants and a display timezone.

    The caller must persist the returned UTC timestamps. Countdown display is
    derived from expires_at_utc, so refreshing the app cannot reset validity.
    """
    if isinstance(validity_minutes, bool) or not isinstance(validity_minutes, int) or validity_minutes <= 0:
        raise ValueError("validity_minutes must be a positive integer")
    try:
        ZoneInfo(timezone_name)
    except (ZoneInfoNotFoundError, ValueError) as exc:
        raise ValueError("Unknown IANA timezone") from exc

    current = issued_at or datetime.now(timezone.utc)
    if current.tzinfo is None or current.utcoffset() is None:
        raise ValueError("issued_at must be timezone-aware")
    issued_utc = current.astimezone(timezone.utc)
    expires_utc = issued_utc + timedelta(minutes=validity_minutes)
    return SignalTiming(issued_utc, expires_utc, timezone_name)
