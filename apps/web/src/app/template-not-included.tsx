// Phase 8: shown when a route is switched off by the wallet template
// this build was generated with (e.g. /send in the receive-only
// merchant template). The route stays unreachable rather than rendering
// a dead screen: the notice names the template and the missing feature,
// and links back to the dashboard.
import { Link } from 'react-router';

import { Button } from '../ui/components/button';
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { TEMPLATE_CONFIG } from '../wallet/template';
import type { TemplateFeature } from '../wallet/template';

const FEATURE_LABELS: Record<TemplateFeature, string> = {
  send: 'Send',
  swap: 'Swap',
  priceAlerts: 'In-app price alerts',
  addressBook: 'Address book',
  multiAccount: 'Wallets',
  watchOnly: 'Watch-only wallets',
};

export function TemplateNotIncluded({ feature }: { feature: TemplateFeature }) {
  // Lane G1: the bare heading + small link sat in a wide empty page.
  // The lock screen's centred card is the established treatment for
  // a system state — same shape, same title size, same buttons. The
  // copy is unchanged.
  return (
    <div
      className="bg-paper text-ink"
      aria-labelledby="template-not-included-title"
      style={{
        minHeight: "70vh",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        padding: "2rem 1rem",
        boxSizing: "border-box",
      }}
    >
      <Card style={{ width: "100%", maxWidth: "30rem", boxShadow: "none" }}>
        <CardHeader style={{ textAlign: "center" }}>
          <CardTitle
            id="template-not-included-title"
            className="font-display"
            style={{ fontSize: "2.25rem", lineHeight: 1.15 }}
          >
            Not part of this template
          </CardTitle>
          <p style={{ lineHeight: 1.5 }}>
            {FEATURE_LABELS[feature]} isn&apos;t included in the {TEMPLATE_CONFIG.name} template
            ({TEMPLATE_CONFIG.id}). Nothing was removed from your wallet — this
            build was generated without it.
          </p>
        </CardHeader>
        <CardContent style={{ display: "grid", gap: "1.25rem" }}>
          <Button asChild variant="primary" size="lg">
            <Link to="/">Back to dashboard</Link>
          </Button>
        </CardContent>
      </Card>
    </div>
  );
}
