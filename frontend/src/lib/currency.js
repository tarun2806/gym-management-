import { useState, useEffect } from "react";
const CURRENCY_MAP = {
  "INR (\u20B9)": { symbol: "\u20B9", code: "INR" },
  "USD ($)": { symbol: "$", code: "USD" },
  "EUR (\u20AC)": { symbol: "\u20AC", code: "EUR" },
  "GBP (\xA3)": { symbol: "\xA3", code: "GBP" }
};
function resolveCurrency(raw) {
  const entry = CURRENCY_MAP[raw || ""] || CURRENCY_MAP["INR (\u20B9)"];
  return {
    symbol: entry.symbol,
    code: entry.code,
    format: (amount) => `${entry.symbol}${amount.toLocaleString("en-IN")}`
  };
}
function useCurrency() {
  const [info, setInfo] = useState(resolveCurrency(null));
  useEffect(() => {
    let cancelled = false;
    import("./api").then(({ api }) => api("/api/settings/app_preferences")).then((prefs) => {
      if (cancelled) return;
      const currency = prefs?.currency;
      setInfo(resolveCurrency(typeof currency === "string" ? currency : null));
    }).catch(() => {
    });
    return () => {
      cancelled = true;
    };
  }, []);
  return info;
}
export {
  CURRENCY_MAP,
  resolveCurrency,
  useCurrency
};
