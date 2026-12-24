// Send from an imported private key (Batch 3, 2026-12-13, owner
// order: wire private-key send). A dedicated screen, reached from
// the imported-keys list on Wallets and from the import screen, so
// the phrase wallet's Send flow is untouched. The flow mirrors its
// honesty rules: validate the recipient, preview against the live
// balance and fee quote, show a full review (from, to, amount,
// network, fee) and bind it with a SigningIntent, ask for the
// password set at import, sign offline with the imported key
// (wallet/private-key-send.ts), then broadcast through the existing
// guarded paths. EVM chains only — an imported key controls one
// EVM address; the screen says so instead of offering chains the
// key cannot spend on. In devnet mode only Ethereum Sepolia can
// send, exactly like the phrase wallet.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { amountPasteHandler } from './amount-paste';
import { EVM_TX_CHAINS } from '../engine/watch-only-families';
import type { ChainId } from '../engine/boundary';
import {
  ensureAdapters,
  ensureDevnetAdapters,
  useWallet,
} from '../state/wallet-context';
import { Button } from '../ui/components/button';
import { Card, CardContent, CardHeader, CardTitle } from '../ui/components/card';
import { CopyButton } from '../ui/components/copy-button';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import {
  EmptyState,
  PageHeader,
  PasswordField,
} from '../ui/components/patterns';
import { getAdapterForMode } from '../wallet/adapters';
import { fetchTokenBalance } from '../wallet/adapters/token-balances';
import { chainConfig } from '../wallet/chains';
import {
  CHAIN_DECIMALS,
  formatNativeWithSymbol,
} from '../wallet/chain-amount-format';
import {
  listImportedPrivateKeys,
  type SealedPrivateKey,
} from '../wallet/private-key-import';
import {
  signEvmOfflineWithImportedKey,
  signEvmTokenOfflineWithImportedKey,
} from '../wallet/private-key-send';
import {
  broadcastSigned,
  broadcastSignedDevnet,
  markBroadcastUnknown,
  previewSendAmount,
  previewTokenSendAmount,
  validateRecipient,
  type SendPreview,
  type TokenSendPreview,
} from '../wallet/send';
import {
  createTransactionIntent,
  type SigningIntent,
} from '../wallet/signing-intent';
import { DEFAULT_TOKENS, type TokenRecord } from '../wallet/tokens';
import { readAddressBook } from '../wallet/address-book';
import {
  buildKnownAddresses,
  lookalikeFamily,
  readDismissedLookalikes,
  recogniseAddress,
} from '../wallet/lookalike';
import { LookalikeWarning } from './lookalike-warning';

type Stage = 'form' | 'review' | 'result';

type Result =
  | { status: 'submitted'; txHash: string; explorerUrl: string | null }
  | { status: 'unsupported'; reason: string; signedTxHex: string }
  | { status: 'unknown'; message: string; signedTxHex: string; txHash: string };

const SELECT_CLASS =
  'h-12 w-full rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink';

export function SendImportedKeyScreen() {
  const { devnetEnabled, vaultAddresses, history } = useWallet();
  const [searchParams] = useSearchParams();
  const [keys] = useState<SealedPrivateKey[]>(() => listImportedPrivateKeys());
  const requestedFromRaw = searchParams.get('from');
  // Iter48: bound the from parameter before case folding.
  const requestedFrom =
    requestedFromRaw !== null && requestedFromRaw.length <= 256
      ? requestedFromRaw.toLowerCase()
      : null;
  const [fromAddress, setFromAddress] = useState<string>(
    () =>
      keys.find(
        (row) => row.address.toLowerCase() === requestedFrom,
      )?.address ??
      keys[0]?.address ??
      '',
  );
  const sealed = keys.find((row) => row.address === fromAddress) ?? null;
  const offeredChains: readonly ChainId[] = devnetEnabled
    ? ['eth']
    : EVM_TX_CHAINS;
  const [chain, setChain] = useState<ChainId>('eth');
  const effectiveChain: ChainId = offeredChains.includes(chain) ? chain : 'eth';
  const config = chainConfig(effectiveChain);
  const chainTokens = useMemo(
    () => DEFAULT_TOKENS.filter((token) => token.chain === effectiveChain),
    [effectiveChain],
  );
  const [tokenContract, setTokenContract] = useState<string>('native');
  const selectedToken: TokenRecord | null =
    chainTokens.find((token) => token.contract === tokenContract) ?? null;
  const [recipient, setRecipient] = useState('');
  const [lookalikeAcknowledged, setLookalikeAcknowledged] = useState('');
  // Row 2.18: same lookalike check as Send. Known = the imported
  // key's own address, vault addresses, address book, history
  // counterparties, dismissed, public labels. Mocked contexts may
  // omit vaultAddresses/history — both are optional-chained.
  const recipientRecognition = recogniseAddress(
    recipient,
    buildKnownAddresses(
      [
        ...(sealed !== null ? [sealed.address] : []),
        ...(vaultAddresses?.[effectiveChain] ?? []),
      ],
      readAddressBook()
        .filter((entry) => entry.chain === effectiveChain)
        .map((entry) => ({ address: entry.address, label: entry.label })),
      (history?.[effectiveChain]?.txs ?? [])
        .map((tx) => tx.counterparty)
        .filter((address): address is string => address !== null),
      lookalikeFamily(effectiveChain),
      readDismissedLookalikes(),
    ),
    lookalikeFamily(effectiveChain),
  );
  const lookalikeBlocked =
    recipientRecognition.state === 'lookalike' &&
    lookalikeAcknowledged !== recipient.trim();
  const [amount, setAmount] = useState('');
  const [stage, setStage] = useState<Stage>('form');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [preview, setPreview] = useState<SendPreview | TokenSendPreview | null>(
    null,
  );
  const [intent, setIntent] = useState<SigningIntent | null>(null);
  const [password, setPassword] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [balanceText, setBalanceText] = useState<string>('Loading…');

  // Claim T9a: a review previewed in one mode must never be signed
  // in the other. Flipping devnet mode clears the preview, intent
  // and stage back to the form (the network label alone updating
  // was the bug: a test-mode review could be signed for mainnet).
  const previousDevnetEnabled = useRef(devnetEnabled);
  useEffect(() => {
    if (previousDevnetEnabled.current === devnetEnabled) return;
    previousDevnetEnabled.current = devnetEnabled;
    setPreview(null);
    setIntent(null);
    setStage('form');
    setError(null);
    setPassword('');
  }, [devnetEnabled]);

  // Live native balance for the chosen key on the chosen chain.
  // Honest states only: loading, the figure, or unavailable with the
  // adapter's reason — never a guessed zero.
  useEffect(() => {
    let cancelled = false;
    if (sealed === null) return;
    setBalanceText('Loading…');
    void (async () => {
      try {
        if (devnetEnabled) await ensureDevnetAdapters();
        else await ensureAdapters();
        const adapter = getAdapterForMode(effectiveChain, devnetEnabled);
        if (!adapter) {
          if (!cancelled) setBalanceText('Balance unavailable for this network.');
          return;
        }
        const balance = await adapter.getBalance(sealed.address);
        if (cancelled) return;
        setBalanceText(
          balance.status === 'ok'
            ? formatNativeWithSymbol(
                balance.data.valueBaseUnits,
                CHAIN_DECIMALS[effectiveChain],
                config.symbol,
              )
            : `Balance unavailable: ${balance.reason}`,
        );
      } catch {
        if (!cancelled) setBalanceText('Balance unavailable right now.');
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [sealed, effectiveChain, devnetEnabled]);

  if (keys.length === 0 || sealed === null) {
    return (
      <section className="space-y-4" aria-label="Send from an imported key">
        <PageHeader title="Send from an imported key" />
        <EmptyState
          title="No imported key on this device"
          action={
            <Button type="button" size="lg" asChild>
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          }
        />
      </section>
    );
  }

  const assetSymbol = selectedToken?.symbol ?? config.symbol;
  const previewOk = preview !== null && preview.ok ? preview : null;

  async function handleReview(): Promise<void> {
    if (lookalikeBlocked) {
      setError('Check the recipient — lookalike address.');
      return;
    }
    if (sealed === null) return;
    setBusy(true);
    setError(null);
    try {
      if (devnetEnabled) await ensureDevnetAdapters();
      else await ensureAdapters();
      const validation = await validateRecipient(effectiveChain, recipient, {
        devnet: devnetEnabled,
      });
      if (!validation.ok) {
        setError(validation.reason);
        return;
      }
      const to = validation.resolvedAddress ?? recipient.trim();
      let next: SendPreview | TokenSendPreview;
      if (selectedToken !== null) {
        const tokenBalance = await fetchTokenBalance({
          chain: effectiveChain,
          contract: selectedToken.contract,
          ownerAddress: sealed.address,
          decimals: selectedToken.decimals,
        });
        next = await previewTokenSendAmount(
          effectiveChain,
          selectedToken,
          sealed.address,
          to,
          amount,
          tokenBalance.status === 'ok'
            ? tokenBalance.data.valueBaseUnits
            : null,
          { devnet: devnetEnabled },
        );
      } else {
        next = await previewSendAmount(
          effectiveChain,
          sealed.address,
          to,
          amount,
          { devnet: devnetEnabled },
        );
      }
      if (!next.ok) {
        setError(next.reason);
        return;
      }
      setPreview(next);
      setIntent(
        selectedToken !== null
          ? createTransactionIntent(
              effectiveChain,
              selectedToken.contract,
              next.amountBaseUnits,
              '0',
              to.toLowerCase(),
            )
          : createTransactionIntent(
              effectiveChain,
              to,
              next.amountBaseUnits,
              '0',
            ),
      );
      setRecipient(to);
      setStage('review');
    } catch (caught: unknown) {
      setError(
        caught instanceof Error
          ? caught.message
          : 'The send could not be prepared. Nothing was signed.',
      );
    } finally {
      setBusy(false);
    }
  }

  async function handleSignAndSend(): Promise<void> {
    if (sealed === null || previewOk === null || intent === null) return;
    setBusy(true);
    setError(null);
    try {
      const adapter = getAdapterForMode(effectiveChain, devnetEnabled);
      if (!adapter) throw new Error("Sending isn't available for this network.");
      const inputs = await adapter.getTxInputs(sealed.address);
      if (inputs.status !== 'ok') throw new Error(inputs.reason);
      if (inputs.data.kind !== 'nonce') {
        throw new Error(
          `We couldn't prepare your ${config.displayName} transaction. Please retry.`,
        );
      }
      const nonce = String(inputs.data.nonce);
      // The review intent binds chain, recipient and amount; the
      // nonce is fetched live at signing, so the intent handed to
      // the signer carries the live nonce with the reviewed fields.
      const signingIntent =
        selectedToken !== null
          ? createTransactionIntent(
              effectiveChain,
              selectedToken.contract,
              previewOk.amountBaseUnits,
              nonce,
              recipient.toLowerCase(),
            )
          : createTransactionIntent(
              effectiveChain,
              recipient,
              previewOk.amountBaseUnits,
              nonce,
            );
      const gasPrice =
        previewOk.maxFeePerGasWei ??
        (() => {
          const fee = BigInt(previewOk.feeBaseUnits);
          const limit = BigInt(previewOk.gasLimitBaseUnits ?? '21000');
          if (fee % limit !== 0n) {
            throw new Error(
              'Fee quote does not match a transfer at the estimated gas limit.',
            );
          }
          return (fee / limit).toString();
        })();
      const options = {
        devnet: devnetEnabled,
        intent: signingIntent,
        maxPriorityFeePerGasWei: previewOk.maxPriorityFeePerGasWei,
        gasLimitBaseUnits: previewOk.gasLimitBaseUnits,
      };
      const signed =
        selectedToken !== null
          ? await signEvmTokenOfflineWithImportedKey(
              effectiveChain,
              sealed,
              password,
              selectedToken.contract,
              recipient,
              previewOk.amountBaseUnits,
              nonce,
              gasPrice,
              options,
            )
          : await signEvmOfflineWithImportedKey(
              effectiveChain,
              sealed,
              password,
              recipient,
              previewOk.amountBaseUnits,
              nonce,
              gasPrice,
              options,
            );
      setPassword('');
      if (!signed.ok) {
        setError(signed.reason);
        return;
      }
      try {
        if (devnetEnabled) {
          const broadcast = await broadcastSignedDevnet(
            effectiveChain,
            signed.signedTxHex,
            { devnet: true },
          );
          setResult({
            status: 'submitted',
            txHash: broadcast.txHash,
            explorerUrl: broadcast.explorerUrl,
          });
        } else {
          const broadcast = await broadcastSigned(
            effectiveChain,
            signed.signedTxHex,
          );
          setResult(
            broadcast.status === 'submitted'
              ? {
                  status: 'submitted',
                  txHash: broadcast.txHash,
                  explorerUrl: broadcast.explorerUrl,
                }
              : {
                  status: 'unsupported',
                  reason: broadcast.reason,
                  signedTxHex: signed.signedTxHex,
                },
          );
        }
      } catch {
        // The transaction is signed; the broadcast outcome is
        // unknown. Never invite a blind resend.
        const unknown = markBroadcastUnknown(signed.txHash);
        setResult({
          status: 'unknown',
          message: unknown.message,
          signedTxHex: signed.signedTxHex,
          txHash: signed.txHash,
        });
      }
      setStage('result');
    } catch (caught: unknown) {
      setPassword('');
      setError(
        caught instanceof Error
          ? caught.message
          : 'The send failed before signing. Nothing was sent.',
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="space-y-4" aria-label="Send from an imported key">
      <PageHeader title="Send from an imported key" />
      <p className="text-sm text-muted-foreground">
        An imported key controls one EVM address. Sends sign offline on
        this device after a review, and ask for the password set at
        import.
        {devnetEnabled
          ? ' Devnet mode is on: this sends test ETH on Ethereum Sepolia.'
          : ''}
      </p>

      {stage === 'form' ? (
        <Card>
          <CardContent className="space-y-4 pt-6">
            {keys.length > 1 ? (
              <div className="space-y-2">
                <Label htmlFor="pk-from">Imported key</Label>
                <select
                  id="pk-from"
                  className={SELECT_CLASS}
                  value={fromAddress}
                  onChange={(event) => { setFromAddress(event.target.value); setError(null); }}
                >
                  {keys.map((row) => (
                    <option key={row.address} value={row.address}>
                      {row.address}
                    </option>
                  ))}
                </select>
              </div>
            ) : (
              <div className="space-y-1">
                <p className="text-sm font-medium">From (imported key)</p>
                <p className="break-all font-mono text-xs">{sealed.address}</p>
              </div>
            )}
            <p className="text-sm text-muted-foreground">
              Balance on {devnetEnabled ? 'Ethereum Sepolia' : config.displayName}
              : {balanceText}
            </p>
            <div className="space-y-2">
              <Label htmlFor="pk-chain">Network</Label>
              <select
                id="pk-chain"
                className={SELECT_CLASS}
                value={effectiveChain}
                disabled={devnetEnabled}
                onChange={(event) => {
                  setChain(event.target.value as ChainId);
                  setTokenContract('native');
                }}
              >
                {offeredChains.map((offered) => (
                  <option key={offered} value={offered}>
                    {devnetEnabled
                      ? 'Ethereum Sepolia (test network)'
                      : chainConfig(offered).displayName}
                  </option>
                ))}
              </select>
            </div>
            {chainTokens.length > 0 && !devnetEnabled ? (
              <div className="space-y-2">
                <Label htmlFor="pk-asset">Asset</Label>
                <select
                  id="pk-asset"
                  className={SELECT_CLASS}
                  value={tokenContract}
                  onChange={(event) => { setTokenContract(event.target.value); setError(null); }}
                >
                  <option value="native">{config.symbol} (native)</option>
                  {chainTokens.map((token) => (
                    <option key={token.contract} value={token.contract}>
                      {token.symbol}
                    </option>
                  ))}
                </select>
              </div>
            ) : null}
            <div className="space-y-2">
              <Label htmlFor="pk-recipient">Recipient address</Label>
              <Input
                id="pk-recipient"
                value={recipient}
                onChange={(event) => { setRecipient(event.target.value); setError(null); }}
                placeholder="0x…"
              />
              {recipient.trim().toLowerCase() ===
              sealed.address.toLowerCase() ? (
                <p className="text-sm text-muted-foreground">
                  This is the imported key's own address — sending to
                  yourself still costs the network fee.
                </p>
              ) : null}
              <LookalikeWarning
                recognition={recipientRecognition}
                acknowledged={!lookalikeBlocked && recipientRecognition.state === 'lookalike'}
                onUseKnown={(address) => { setRecipient(address); setError(null); }}
                onAcknowledge={() => setLookalikeAcknowledged(recipient.trim())}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="pk-amount">Amount ({assetSymbol})</Label>
              <Input
                id="pk-amount"
                value={amount}
                inputMode="decimal"
                onChange={(event) => { setAmount(event.target.value); setError(null); }}
                onPaste={amountPasteHandler((value) => { setAmount(value); setError(null); })}
                placeholder="0.0"
              />
            </div>
            {error !== null ? (
              <p role="alert" className="text-sm text-destructive">
                {error}
              </p>
            ) : null}
            <Button
              type="button"
              size="lg"
              disabled={busy || recipient.trim() === '' || amount.trim() === '' || lookalikeBlocked}
              onClick={() => void handleReview()}
            >
              {busy ? 'Checking…' : 'Review send'}
            </Button>
          </CardContent>
        </Card>
      ) : null}

      {stage === 'review' && previewOk !== null ? (
        <Card>
          <CardHeader>
            <CardTitle>Review before signing</CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            <dl className="space-y-2 text-sm">
              <div>
                <dt className="font-medium">From (imported key)</dt>
                <dd className="break-all font-mono text-xs">{sealed.address}</dd>
              </div>
              <div>
                <dt className="font-medium">To</dt>
                <dd className="break-all font-mono text-xs">{recipient}</dd>
              </div>
              <div>
                <dt className="font-medium">Amount</dt>
                <dd>
                  {amount} {assetSymbol}
                </dd>
              </div>
              <div>
                <dt className="font-medium">Network</dt>
                <dd>
                  {devnetEnabled
                    ? 'Ethereum Sepolia (test network, chain id 11155111)'
                    : `${config.displayName} (chain id ${config.evmChainId ?? '—'})`}
                </dd>
              </div>
              <div>
                <dt className="font-medium">Network fee (estimate)</dt>
                <dd>
                  {formatNativeWithSymbol(
                    previewOk.feeBaseUnits,
                    CHAIN_DECIMALS[effectiveChain],
                    config.symbol,
                  )}
                </dd>
                <dd className="text-muted-foreground">{previewOk.feeNote}</dd>
              </div>
              {selectedToken === null && 'totalBaseUnits' in previewOk ? (
                <div>
                  <dt className="font-medium">Total leaving this address</dt>
                  <dd>
                    {formatNativeWithSymbol(
                      previewOk.totalBaseUnits,
                      CHAIN_DECIMALS[effectiveChain],
                      config.symbol,
                    )}
                  </dd>
                </div>
              ) : null}
            </dl>
            <p className="text-sm text-muted-foreground">
              Anyone who has ever seen this key can also spend from it.
              Signing happens offline on this device; the signed
              transaction is then sent to the network. This cannot be
              undone.
            </p>
            {/* Iter57: shared PasswordField for the Show/Hide
                toggle every other password field already has. */}
            <PasswordField
              id="pk-password"
              label={
                sealed.hasPassword
                  ? 'Password set at import'
                  : 'Password set at import (none was set — leave empty)'
              }
              autoComplete="current-password"
              value={password}
              onChange={(event) => { setPassword(event.target.value); setError(null); }}
            />
            {error !== null ? (
              <p role="alert" className="text-sm text-destructive">
                {error}
              </p>
            ) : null}
            <div className="flex flex-wrap gap-3">
              <Button
                type="button"
                size="lg"
                disabled={busy || (sealed.hasPassword && password === '')}
                onClick={() => void handleSignAndSend()}
              >
                {busy ? 'Signing…' : 'Sign and send'}
              </Button>
              <Button
                type="button"
                variant="secondary"
                size="lg"
                disabled={busy}
                onClick={() => {
                  setStage('form');
                  setPreview(null);
                  setIntent(null);
                  setPassword('');
                  setError(null);
                }}
              >
                Back
              </Button>
            </div>
          </CardContent>
        </Card>
      ) : null}

      {stage === 'result' && result !== null ? (
        <Card>
          <CardHeader>
            <CardTitle>
              {result.status === 'submitted'
                ? 'Sent'
                : result.status === 'unsupported'
                  ? 'Signed, not sent'
                  : 'Outcome unknown'}
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            {result.status === 'submitted' ? (
              <>
                <p className="text-sm">
                  Submitted to{' '}
                  {devnetEnabled ? 'Ethereum Sepolia' : config.displayName}.
                  Confirmation is up to the network.
                </p>
                <p className="break-all font-mono text-xs">{result.txHash}</p>
                {result.explorerUrl !== null ? (
                  <p>
                    <a
                      className="font-medium text-link underline underline-offset-4"
                      href={result.explorerUrl}
                      target="_blank"
                      rel="noreferrer"
                    >
                      View on the explorer
                    {/* Iter65: a new-tab link did not say so. */}
                    <span className="sr-only"> (opens in a new tab)</span>
                    </a>
                  </p>
                ) : null}
              </>
            ) : null}
            {result.status === 'unsupported' ? (
              <>
                <p className="text-sm">{result.reason}</p>
                <p className="break-all font-mono text-xs">
                  {result.signedTxHex}
                </p>
                <CopyButton value={result.signedTxHex} label="Copy signed transaction" />
              </>
            ) : null}
            {result.status === 'unknown' ? (
              <>
                <p className="text-sm">{result.message}</p>
                <p className="break-all font-mono text-xs">{result.txHash}</p>
                <p className="break-all font-mono text-xs">
                  {result.signedTxHex}
                </p>
                <CopyButton value={result.signedTxHex} label="Copy signed transaction" />
              </>
            ) : null}
            <div className="flex flex-wrap gap-3">
              <Button type="button" asChild>
                <Link to="/wallets">Back to Wallets</Link>
              </Button>
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  setStage('form');
                  setResult(null);
                  setPreview(null);
                  setIntent(null);
                  setRecipient('');
                  setAmount('');
                }}
              >
                Send again
              </Button>
            </div>
          </CardContent>
        </Card>
      ) : null}
    </section>
  );
}
