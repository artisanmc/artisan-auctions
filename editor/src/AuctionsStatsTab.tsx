import { type ModuleStatsProps, injectModuleStyles, statsBreakdown, statsQuery, useStatsRead } from "@artisan/editor-sdk";
import type { ReactElement } from "react";
import { useT } from "./i18n";
import { EVENTS, MARKET_QUERY, currencies, marketRows } from "./stats";
import { AUCTIONS_CSS } from "./styles";
import { CurrencyStats } from "./CurrencyStats";

/**
 * The Auctions tab of the Statistics space: one currency at a time (kept in the URL as the
 * tab's focus), since amounts of two currencies never add up. What happened over the period
 * comes from the house's events; what it holds now from a figure the server computes.
 */
export function AuctionsStatsTab(props: ModuleStatsProps): ReactElement {
  injectModuleStyles("auctions", AUCTIONS_CSS);
  const t = useT();
  const { serverId, period, player } = props;
  const traded = useStatsRead(`${serverId}|currencies|${period.from}|${period.to}|${player ?? ""}`, () =>
    statsBreakdown(serverId, { event: EVENTS.sold, from: period.from, to: period.to, player }, "currency"),
  );
  const market = useStatsRead(`${serverId}|market`, () =>
    statsQuery(serverId, MARKET_QUERY).then((r) => marketRows(r.rows)),
  );
  if (traded.error) return <p className="aa-stats-empty">{t("unavailable")}</p>;
  const offered = currencies(traded.data, market.data);
  const chosen = offered.includes(props.focus ?? "") ? (props.focus as string) : offered[0];
  if (!chosen) {
    return traded.loading ? <p className="aa-stats-empty">…</p> : <p className="aa-stats-empty">{t("noData")}</p>;
  }
  return (
    <div className="aa-stats">
      {offered.length > 1 && (
        <label className="aa-stats-pick">
          <span className="aa-h">{t("currency")}</span>
          <select className="select" value={chosen} onChange={(e) => props.onFocus(e.target.value)}>
            {offered.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
        </label>
      )}
      <CurrencyStats key={chosen} {...props} currency={chosen} market={market} />
    </div>
  );
}
