// G-02 Lane C — pre-send simulation in the live browser, mocked ETH RPC.
//
// Creates a disposable test wallet, drives a native ETH send to Review,
// and proves: (1) the Simulation section shows ok; (2) a reverting
// eth_call blocks the send with the reason; (3) an unreachable
// simulation still sends. No real funds move: the wallet is fresh and
// empty, the RPC is mocked at the network layer, the broadcast is
// mocked. Screenshots at 1280 px and 390 px.
//
// The mock answers the ETH JSON-RPC methods the send flow calls
// (chain id, balance, gas price, fee history, gas estimate, nonce,
// eth_call, broadcast, receipt) with fixed values shaped like real
// responses: 10 ETH balance, 20 gwei gas price, 21,000 gas. Only the
// simulation-shaped eth_call (data '0x' to the recipient) varies by
// test mode; other eth_calls (token balance reads) report zero.
import { expect, test, type Page, type Route } from '@playwright/test';
import {
  createTestWallet,
  gotoInApp,
  setupMaskedScreenshots,
  unlockTestWallet,
} from './helpers';

setupMaskedScreenshots();

const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const ETH_RPC_HOSTS = [
  '**/ethereum-rpc.publicnode.com**',
  '**/eth.drpc.org**',
];
const TEN_ETH = '0x8ac7230489e80000';
const GAS_PRICE = '0x4a817c800'; // 20 gwei
const FAKE_TX_HASH = `0x${'ab'.repeat(32)}`;

type SimMode = 'ok' | 'revert' | 'unavailable';

/** Fake ETH JSON-RPC for the whole send flow; only the simulation eth_call varies. */
async function installEthRpcMock(page: Page, mode: SimMode): Promise<void> {
  const handler = async (route: Route) => {
    const request = route.request();
    let body: { method?: string; params?: unknown[]; id?: unknown } = {};
    try {
      body = JSON.parse(request.postData() ?? '{}') as typeof body;
    } catch {
      // Unparseable body: let the request through unanswered.
    }
    const method = body.method ?? '';
    const id = body.id ?? 1;
    const ok = (result: unknown) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ jsonrpc: '2.0', id, result }),
      });
    const err = (code: number, message: string) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          jsonrpc: '2.0',
          id,
          error: { code, message },
        }),
      });
    switch (method) {
      case 'eth_chainId':
        return ok('0x1');
      case 'eth_blockNumber':
        return ok('0x1312d00');
      case 'eth_getBalance':
        return ok(TEN_ETH);
      case 'eth_gasPrice':
        return ok(GAS_PRICE);
      case 'eth_maxPriorityFeePerGas':
        return ok('0x3b9aca00');
      case 'eth_feeHistory':
        return ok({
          oldestBlock: '0x1312cf0',
          baseFeePerGas: ['0x4a817c800', '0x4a817c800'],
          gasUsedRatio: [0.5],
          reward: [['0x3b9aca00']],
        });
      case 'eth_getBlockByNumber':
        return ok({
          number: '0x1312d00',
          hash: `0x${'cd'.repeat(32)}`,
          parentHash: `0x${'ef'.repeat(32)}`,
          baseFeePerGas: '0x4a817c800',
          gasLimit: '0x1c9c380',
          gasUsed: '0x0',
          timestamp: '0x693b0000',
        });
      case 'eth_estimateGas':
        return ok('0x5208');
      case 'eth_getTransactionCount':
        return ok('0x0');
      case 'eth_sendRawTransaction':
        return ok(FAKE_TX_HASH);
      case 'eth_getTransactionReceipt':
        return ok({
          transactionHash: FAKE_TX_HASH,
          transactionIndex: '0x0',
          blockNumber: '0x1312d00',
          blockHash: `0x${'cd'.repeat(32)}`,
          from: '0x0000000000000000000000000000000000000000',
          to: RECIPIENT,
          status: '0x1',
          gasUsed: '0x5208',
          logs: [],
        });
      case 'eth_getTransactionByHash':
        return ok({
          hash: FAKE_TX_HASH,
          blockNumber: '0x1312d00',
          from: '0x0000000000000000000000000000000000000000',
          to: RECIPIENT,
          value: '0x6f05b59d3b20000',
          gas: '0x5208',
          gasPrice: GAS_PRICE,
        });
      case 'eth_getCode':
        // No Multicall deployment: per-token balance reads follow.
        return ok('0x');
      case 'eth_call': {
        const call = (body.params?.[0] ?? {}) as {
          to?: string;
          data?: string;
        };
        // The simulation call is the plain transfer call (data '0x');
        // token balance reads carry balanceOf/multicall calldata.
        if (call.data === '0x') {
          if (mode === 'revert') {
            return err(
              3,
              'execution reverted: ERC20: transfer amount exceeds balance',
            );
          }
          if (mode === 'unavailable') return route.abort();
          return ok('0x');
        }
        return ok(`0x${'00'.repeat(32)}`);
      }
      default:
        return route.abort();
    }
  };
  for (const host of ETH_RPC_HOSTS) await page.route(host, handler);
}

/** Drive a fresh wallet to the ETH native details step. */
async function reachEthDetails(page: Page): Promise<void> {
  await gotoInApp(page, 'Send');
  await unlockTestWallet(page);
  await expect(page.getByRole('heading', { name: 'Send' })).toBeVisible();
  // Send opens on the last-used chain's details step (Ethereum for
  // a fresh wallet); step back to the network picker only when it
  // opens somewhere else. The step-back button is "Change token"
  // on the details step, "Change network" on the token step.
  for (let i = 0; i < 3; i++) {
    if (
      (await page.getByText('Address & amount · Ethereum').count()) > 0 ||
      (await page
        .getByRole('heading', { name: 'Choose a network' })
        .count()) > 0
    )
      break;
    await page
      .getByRole('button', { name: /Change (token|network)/ })
      .first()
      .click();
  }
  if (
    (await page.getByRole('heading', { name: 'Choose a network' }).count()) >
    0
  ) {
    await page.getByPlaceholder('Search chains…').fill('Ethereum');
    await page.getByRole('option', { name: /Ethereum/ }).first().click();
    await expect(
      page.getByRole('heading', { name: 'Token · Ethereum' }),
    ).toBeVisible();
    await page
      .getByRole('button', { name: /Ethereum · ETH · Native coin/ })
      .click();
  }
  await expect(page.getByText('Address & amount · Ethereum')).toBeVisible();
}

/** Fill recipient + amount and enter Review. */
async function reachReview(page: Page): Promise<void> {
  const recipient = page.locator('#send-recipient');
  await expect(recipient).toBeVisible({ timeout: 30_000 });
  await recipient.fill(RECIPIENT);
  await page.locator('#send-amount').fill('0.5');
  await page.getByRole('button', { name: 'Review', exact: true }).click();
  await expect(
    page.getByRole('heading', { name: 'Review your send' }),
  ).toBeVisible({ timeout: 30_000 });
}

test('E2E-19 G-02: review shows the Simulation section, ok sends', async ({
  page,
}) => {
  test.setTimeout(600_000);
  await installEthRpcMock(page, 'ok');
  await createTestWallet(page);
  await reachEthDetails(page);
  await reachReview(page);

  // The Simulation section: positive row, expected outcome, no
  // approvals change.
  const section = page.locator('h2', { hasText: 'Simulation' });
  await expect(section).toBeVisible();
  await expect(
    page.getByText('Simulation: this send will go through.'),
  ).toBeVisible();
  await expect(page.getByText('No token approvals change.')).toBeVisible();

  // 1280 px: the section fits the desktop review.
  await page.setViewportSize({ width: 1280, height: 800 });
  await section.scrollIntoViewIfNeeded();
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/g02-simulation/review-ok-1280.png' });

  // 390 px: the section fits the phone review without clipping.
  await page.setViewportSize({ width: 390, height: 844 });
  await section.scrollIntoViewIfNeeded();
  await page.waitForTimeout(500);
  await page.screenshot({ path: 'test-results/g02-simulation/review-ok-390.png' });
  await page.setViewportSize({ width: 1280, height: 800 });

  // The mocked send completes: sign + mocked broadcast. The hash
  // appears three times on the result screen (explorer link, hash
  // row, status line), so the exact match picks the hash row.
  await page.getByRole('button', { name: 'Send', exact: true }).click();
  await expect(
    page.getByText('Sent — track it on the explorer.'),
  ).toBeVisible({ timeout: 60_000 });
  await expect(
    page.getByText(FAKE_TX_HASH, { exact: true }),
  ).toBeVisible();
});

test('E2E-19 G-02: a reverting simulation blocks the send with the reason', async ({
  page,
}) => {
  test.setTimeout(600_000);
  await installEthRpcMock(page, 'revert');
  await createTestWallet(page);
  await reachEthDetails(page);
  await reachReview(page);

  // The review-time run already shows the revert prominently...
  await expect(
    page.getByText(
      'This send would revert: ERC20: transfer amount exceeds balance',
    ),
  ).toBeVisible({ timeout: 30_000 });
  // ...but Send stays enabled: the tap-time re-run is the enforcement.
  await expect(
    page.getByRole('button', { name: 'Send', exact: true }),
  ).toBeEnabled();

  await page.getByRole('button', { name: 'Send', exact: true }).click();
  // Still on review, blocked with the reason — nothing sent. The
  // reason shows twice after the tap (Simulation section + the error
  // below the review), so the first match is asserted.
  await expect(
    page.getByRole('heading', { name: 'Review your send' }),
  ).toBeVisible();
  await expect(
    page
      .getByText(
        'This send would revert: ERC20: transfer amount exceeds balance',
      )
      .first(),
  ).toBeVisible();
  await expect(
    page.getByText('Sent — track it on the explorer.'),
  ).toHaveCount(0);
});

test('E2E-19 G-02: an unavailable simulation still sends', async ({
  page,
}) => {
  test.setTimeout(600_000);
  await installEthRpcMock(page, 'unavailable');
  await createTestWallet(page);
  await reachEthDetails(page);
  await reachReview(page);

  // The review warns honestly and the send is still allowed.
  await expect(
    page.getByText(/Simulation unavailable:/),
  ).toBeVisible({ timeout: 30_000 });
  await expect(
    page.getByText('You can still send — this send was not checked.'),
  ).toBeVisible();

  await page.getByRole('button', { name: 'Send', exact: true }).click();
  await expect(
    page.getByText('Sent — track it on the explorer.'),
  ).toBeVisible({ timeout: 60_000 });
  await expect(
    page.getByText(FAKE_TX_HASH, { exact: true }),
  ).toBeVisible();
});
