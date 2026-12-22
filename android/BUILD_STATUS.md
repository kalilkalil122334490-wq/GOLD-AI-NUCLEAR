# Android foundation status

This directory contains the initial native Android application module.

Implemented in this scaffold:
- Native Android launch activity and XAUUSD status dashboard.
- Explicit disconnected state when no verified XM/MT5 feed is configured.
- No fabricated prices, candles, or trade recommendations.
- Gradle build workflow that produces a debug APK artifact when the build succeeds.

Not yet implemented or verified:
- MT5 bridge and authenticated live market data.
- Live OHLC candlestick chart and streaming updates.
- Production signal service, news/calendar feed, and push notifications.
- Device installation and end-to-end testing.

Do not treat this scaffold APK as a finished trading application.
