// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import {
  clearBackupDone,
  readBackupDone,
  writeBackupDone,
} from './backup-state';
import { createVault, deleteVault } from './vault';

// S3-A (P1 item 8): the backup-completion flag. It records that the
// phrase was revealed on the Backup screen or a set of backup shares
// was created — nothing about the phrase itself is stored here.
describe('backup-state', () => {
  it('is unset by default, set by write, cleared by clear', () => {
    localStorage.clear();
    expect(readBackupDone()).toBe(false);
    writeBackupDone();
    expect(readBackupDone()).toBe(true);
    clearBackupDone();
    expect(readBackupDone()).toBe(false);
    localStorage.clear();
  });

  it('deleting the vault clears the flag', async () => {
    localStorage.clear();
    deleteVault();
    await createVault(
      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
      'correct horse battery staple',
      ['bawa-evm-bip44-v1'],
    );
    writeBackupDone();
    expect(readBackupDone()).toBe(true);
    deleteVault();
    expect(readBackupDone()).toBe(false);
    localStorage.clear();
  });

  it('deleting the vault clears wallet-scoped leftovers (iter22)', async () => {
    localStorage.clear();
    deleteVault();
    await createVault(
      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
      'correct horse battery staple',
      ['bawa-evm-bip44-v1'],
    );
    const leftovers = [
      'bawa-vault-addresses:v1',
      'bawa-vault-addresses-devnet:v1',
      'bawa-vault-passphrase-used',
      'bawa-discovered-receive:v1',
      'bawa-receive-index:v1',
      'bawa-api-key:v1',
      'bawa:balances-cache:v1',
      'bawa:history-cache:v1',
      'bawa:token-balances-cache:v1',
    'bawa:token-balances-cache:v2',
      'bawa:hero-total-cache:v1',
    ];
    for (const key of leftovers) localStorage.setItem(key, 'x');
    localStorage.setItem('bawa-watch-only-xpubs', 'keep');
    deleteVault();
    for (const key of leftovers) {
      expect(localStorage.getItem(key)).toBeNull();
    }
    // Watch-only wallets are a separate wallet type and survive.
    expect(localStorage.getItem('bawa-watch-only-xpubs')).toBe('keep');
    localStorage.clear();
  });
});
