//+------------------------------------------------------------------+
//| GOLD AI NUCLEAR - XM MT5 Read-Only Bridge EA                     |
//| Prototype source: MetaEditor compile/live relay tests required.   |
//| READ ONLY: no order/trade APIs are used in this file.            |
//+------------------------------------------------------------------+
#property strict
#property version   "1.10"
#property description "Read-only XAUUSD quote and completed OHLC publisher"

input string InpSymbol       = "XAUUSD";
input string InpQuoteUrl     = "";   // HTTPS quote endpoint supplied by relay operator
input string InpCandleUrl    = "";   // HTTPS candle endpoint supplied by relay operator
input string InpBridgeToken  = "";   // Separate revocable relay token; never an XM password
input int    InpIntervalSec  = 2;
input int    InpHttpTimeout  = 10000;
input int    InpHistoryBars  = 400;  // Completed bars per timeframe, 220..1000

ENUM_TIMEFRAMES g_timeframes[7] =
  { PERIOD_M1, PERIOD_M5, PERIOD_M15, PERIOD_M30,
    PERIOD_H1, PERIOD_H4, PERIOD_D1 };
string g_tf_names[7] = { "M1", "M5", "M15", "M30", "H1", "H4", "D1" };
datetime g_last_bar_time[7];
datetime g_history_retry_after[7];
bool g_history_sent[7];

bool IsHttps(const string url)
  {
   return (StringFind(url, "https://") == 0);
  }

bool ValidBar(const MqlRates &bar)
  {
   return (bar.time > 0 && bar.open > 0.0 && bar.high > 0.0 &&
           bar.low > 0.0 && bar.close > 0.0 &&
           bar.high >= MathMax(bar.open, bar.close) &&
           bar.low <= MathMin(bar.open, bar.close) &&
           bar.high >= bar.low);
  }

bool PostJson(const string url, const string payload)
  {
   if(!IsHttps(url) || StringLen(InpBridgeToken) == 0)
      return false;

   char data[];
   char response[];
   string response_headers;
   int copied = StringToCharArray(payload, data, 0, WHOLE_ARRAY, CP_UTF8);
   if(copied <= 1)
      return false;
   ArrayResize(data, copied - 1);

   string headers = "Content-Type: application/json\r\nAuthorization: Bearer "
                    + InpBridgeToken + "\r\n";
   ResetLastError();
   int status = WebRequest("POST", url, headers, InpHttpTimeout,
                           data, response, response_headers);
   if(status < 200 || status >= 300)
     {
      Print("Bridge POST failed; HTTP status=", status,
            " terminal error=", GetLastError());
      return false;
     }
   return true;
  }

bool PublishQuote()
  {
   MqlTick tick;
   if(!SymbolInfoTick(InpSymbol, tick))
      return false;
   if(tick.bid <= 0.0 || tick.ask <= 0.0 || tick.ask < tick.bid ||
      tick.time_msc <= 0)
      return false;

   string payload = StringFormat(
      "{\"schema\":\"gold-xm-bridge.v1\",\"type\":\"quote\","
      "\"symbol\":\"%s\",\"bid\":%.10f,\"ask\":%.10f,"
      "\"time_msc\":%I64d,\"source\":\"XM_MT5\"}",
      InpSymbol, tick.bid, tick.ask, tick.time_msc);
   return PostJson(InpQuoteUrl, payload);
  }

bool PublishHistoryBatch(const int index)
  {
   MqlRates bars[];
   ArraySetAsSeries(bars, false);
   int copied = CopyRates(InpSymbol, g_timeframes[index], 1,
                          InpHistoryBars, bars);
   // Do not announce an incomplete history as a full chart history.
   if(copied != InpHistoryBars)
     {
      Print("Waiting for full history: ", g_tf_names[index],
            " received=", copied, " required=", InpHistoryBars);
      return false;
     }

   string items = "";
   datetime previous_time = 0;
   for(int i = 0; i < copied; i++)
     {
      if(!ValidBar(bars[i]) || bars[i].time <= previous_time)
         return false;
      if(i > 0)
         items += ",";
      items += StringFormat(
         "{\"time\":%I64d,\"open\":%.10f,\"high\":%.10f,"
         "\"low\":%.10f,\"close\":%.10f,\"tick_volume\":%I64d,"
         "\"completed\":true}",
         (long)bars[i].time, bars[i].open, bars[i].high,
         bars[i].low, bars[i].close, (long)bars[i].tick_volume);
      previous_time = bars[i].time;
     }

   string payload = StringFormat(
      "{\"schema\":\"gold-xm-bridge.v1\",\"type\":\"candle_batch\","
      "\"symbol\":\"%s\",\"timeframe\":\"%s\","
      "\"source\":\"XM_MT5\",\"bars\":[%s]}",
      InpSymbol, g_tf_names[index], items);

   if(!PostJson(InpCandleUrl, payload))
      return false;

   g_last_bar_time[index] = bars[copied - 1].time;
   g_history_sent[index] = true;
   Print("Published ", copied, " completed bars for ", g_tf_names[index]);
   return true;
  }

bool PublishNewestCompletedBar(const int index)
  {
   MqlRates bars[];
   ArraySetAsSeries(bars, false);
   if(CopyRates(InpSymbol, g_timeframes[index], 1, 1, bars) != 1)
      return false;

   MqlRates bar = bars[0];
   if(!ValidBar(bar) || bar.time <= g_last_bar_time[index])
      return false;

   string payload = StringFormat(
      "{\"schema\":\"gold-xm-bridge.v1\",\"type\":\"candle\","
      "\"symbol\":\"%s\",\"timeframe\":\"%s\","
      "\"time\":%I64d,\"open\":%.10f,\"high\":%.10f,"
      "\"low\":%.10f,\"close\":%.10f,\"tick_volume\":%I64d,"
      "\"completed\":true,\"source\":\"XM_MT5\"}",
      InpSymbol, g_tf_names[index], (long)bar.time,
      bar.open, bar.high, bar.low, bar.close, (long)bar.tick_volume);

   if(!PostJson(InpCandleUrl, payload))
      return false;

   g_last_bar_time[index] = bar.time;
   return true;
  }

int OnInit()
  {
   if(StringLen(InpSymbol) == 0 || !IsHttps(InpQuoteUrl) ||
      !IsHttps(InpCandleUrl) || StringLen(InpBridgeToken) == 0 ||
      InpIntervalSec < 1 || InpHistoryBars < 220 || InpHistoryBars > 1000)
     {
      Print("Configure exact symbol, HTTPS relay URLs, relay token, and 220..1000 history bars.");
      return INIT_PARAMETERS_INCORRECT;
     }
   if(!SymbolSelect(InpSymbol, true))
     {
      Print("Could not select configured broker symbol: ", InpSymbol);
      return INIT_FAILED;
     }
   ArrayInitialize(g_last_bar_time, 0);
   ArrayInitialize(g_history_retry_after, 0);
   ArrayInitialize(g_history_sent, false);
   EventSetTimer(InpIntervalSec);
   return INIT_SUCCEEDED;
  }

void OnDeinit(const int reason)
  {
   EventKillTimer();
  }

void OnTimer()
  {
   PublishQuote();
   for(int i = 0; i < ArraySize(g_timeframes); i++)
     {
      if(!g_history_sent[i])
        {
         if(TimeLocal() >= g_history_retry_after[i])
           {
            if(!PublishHistoryBatch(i))
               g_history_retry_after[i] = TimeLocal() + 30;
           }
        }
      else
         PublishNewestCompletedBar(i);
     }
  }

void OnTick()
  {
   // Timer controls publishing cadence; no trade action is performed here.
  }
//+------------------------------------------------------------------+
