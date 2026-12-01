// Phase 8: shown when a route is switched off by the wallet template
// this build was generated with (e.g. /send in the receive-only
// merchant template). The route stays unreachable rather than rendering
// a dead screen: the notice names the template and the missing feature,
// and links back to the dashboard.
import { Link } from 'react-router';

import { TEMPLATE_CONFIG } from '../config/template';
import type { TemplateFeature } from '../config/template';

const FEATURE_LABELS: Record<TemplateFeature, string> = {
  send: 'Send',
  swap: 'Swap',
  priceAlerts: 'Price alerts',
  addressBook: 'Address book',
  multiAccount: 'Wallets',
  watchOnly: 'Watch-only wallets',
};

export function TemplateNotIncluded({ feature }: { feature: TemplateFeature }) {
  return (
    <section className="space-y-3">
      <h2 className="font-semibold text-ink">Not part of this template</h2>
      <p className="text-sm leading-5 text-ink">
        {FEATURE_LABELS[feature]} isn&apos;t included in the {TEMPLATE_CONFIG.name} template
        ({TEMPLATE_CONFIG.id}). Nothing was removed from your wallet — this
        build was generated without it.
      </p>
      <Link to="/" className="text-ink underline underline-offset-4">
        Back to dashboard
      </Link>
    </section>
  );
}
