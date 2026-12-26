# Builder tools: offline generation and separate backups (A081)

The tools in this folder generate and verify wallet material
locally. The builder flow treats generation as an offline
step:

1. **Go offline first.** Disconnect or enable airplane mode
   before running `hdwallet-gen/generate.js`, in a private,
   unrecorded terminal. The generator prints this reminder
   before any secret exists and clears the terminal and
   scrollback around the reveal.
2. **Seed and key are shown together once.** Write the
   recovery phrase and the data key down separately, confirm
   them, and let the terminal clear. Strings in a JS process
   cannot be reliably zeroed, so the protection is a short,
   private, offline session, not memory wiping.
3. **Backups live apart.** The default secrets directory is
   `~/.bawa/secrets`, outside the repository checkout, so a
   copied or committed tree does not carry the seed bundle.
   Set `BAWA_SECRETS_DIR` to put it on separate media, and
   keep the written phrase backup in a different place from
   both the device and the encrypted bundle.
4. **Keys travel by pipe, not environment.** A supplied data
   key goes over `BAWA_DATA_KEY_FD`; the environment form
   (`BAWA_DATA_KEY_HEX`) warns because same-user processes
   can read it. `decrypt_seed.py` prints only to the
   terminal, with a warning, never to a pipe or file.
5. **Public-key comparison stays public.** `compare.js`
   reads extended public keys from `BAWA_ENV_FILE`; the
   repository-root `.env` default warns, so public material
   can move outside the checkout too.

The WASM Wallet Core module is a pinned dependency: its
randomness and derivation are trusted as the qualified
library (see `docs/SUPPLY-CHAIN.md`), and the generator
verifies deterministic regression vectors before creating a
fresh wallet.
