import unittest
from datetime import datetime, timedelta, timezone

from engine.signal_timing import create_signal_timing


class SignalTimingTests(unittest.TestCase):
    def test_converts_issue_and_expiry_to_turkey_time(self):
        issued = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
        timing = create_signal_timing(validity_minutes=45, issued_at=issued)
        self.assertEqual(timing.issued_at_local.hour, 15)
        self.assertEqual(timing.issued_at_local.minute, 0)
        self.assertEqual(timing.expires_at_local.hour, 15)
        self.assertEqual(timing.expires_at_local.minute, 45)

    def test_countdown_uses_absolute_expiry(self):
        issued = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
        timing = create_signal_timing(validity_minutes=30, issued_at=issued)
        later = issued + timedelta(minutes=12, seconds=20)
        self.assertEqual(timing.remaining_seconds(now=later), 1060)

    def test_expired_signal_is_not_active(self):
        issued = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
        timing = create_signal_timing(validity_minutes=5, issued_at=issued)
        self.assertEqual(timing.status(now=issued + timedelta(minutes=5)), "EXPIRED")

    def test_invalidation_overrides_active_timer(self):
        issued = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
        timing = create_signal_timing(validity_minutes=30, issued_at=issued)
        self.assertEqual(timing.status(now=issued, invalidated=True), "INVALIDATED")

    def test_rejects_naive_datetime(self):
        with self.assertRaisesRegex(ValueError, "timezone-aware"):
            create_signal_timing(validity_minutes=10, issued_at=datetime(2026, 12, 22, 12, 0))

    def test_rejects_invalid_duration_and_timezone(self):
        with self.assertRaises(ValueError):
            create_signal_timing(validity_minutes=0)
        with self.assertRaisesRegex(ValueError, "timezone"):
            create_signal_timing(validity_minutes=10, timezone_name="Not/AZone")


if __name__ == "__main__":
    unittest.main()
