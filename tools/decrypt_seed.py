#!/usr/bin/env python3
"""Decrypt Bawa's AES-256-GCM seed artifact in a controlled terminal.

Default behavior prints the recovered mnemonic to the controlling terminal,
not ordinary stdout, and never writes the plaintext to disk. Use --stdout
only when an explicit machine-readable pipeline is truly required.

The recovered text is validated as a BIP-39 mnemonic (English wordlist
plus checksum) before it is returned: a bundle that decrypts to
non-wordlist words or a bad checksum is refused rather than handed to
the operator as a mnemonic.

Key input: prefer the non-echoing prompt. A data key supplied through
the BAWA_DATA_KEY environment variable is visible to other processes
running as the same user (and to privileged local processes) that can
inspect the process environment; use it only on a trusted machine and
clear it afterwards. A warning is printed on stderr whenever the
environment key is used.
"""
from __future__ import annotations

import argparse
import base64
import binascii
import errno
import getpass
import json
import os
import re
import stat
import sys
import tempfile
import warnings

# Seed-bundle AAD, FROZEN (fix-audit-3 Lane C, L7 L10): every bundle was
# encrypted with this literal as its AES-256-GCM AAD (see generate.js
# SEED_BUNDLE_AAD). Changing it breaks decryption of every existing
# bundle. The legacy name is load-bearing and has no expiry by design.
AAD = b"nova-shop-seed-v1"

# The tools live one level below the repository root.
BASE = os.path.realpath(os.path.join(os.path.dirname(__file__), ".."))


def resolve_secrets_dir(env=None):
    """Resolve the secrets directory (guarded BAWA_SECRETS_DIR migration).

    Canonical name BAWA_SECRETS_DIR; NOVA_SECRETS_DIR is accepted during
    the one-release compatibility window with a deprecation warning.
    Both names set to different values refuses to run; neither set uses
    the repository-root default. Diagnostics name variables only, never
    values. Same shape as tools/make_wallet.py's resolve_secrets_dir —
    the two tools must agree on where the bundle lives (M-05: this
    tool used to ignore NOVA_SECRETS_DIR and default to a CWD-relative
    ``secrets/seed.enc.json``, so the launcher's no-path invocation
    failed from any other directory).
    """
    if env is None:
        env = os.environ

    def _value(name):
        value = env.get(name)
        return value if isinstance(value, str) and value else None

    fresh = _value("BAWA_SECRETS_DIR")
    legacy = _value("NOVA_SECRETS_DIR")
    if fresh is not None and legacy is not None:
        if os.path.expanduser(fresh) != os.path.expanduser(legacy):
            raise SystemExit(
                "conflicting secrets directories: BAWA_SECRETS_DIR and "
                "NOVA_SECRETS_DIR are both set to different values; set only one"
            )
        print(
            "warning: NOVA_SECRETS_DIR is deprecated; use BAWA_SECRETS_DIR",
            file=sys.stderr,
        )
        return os.path.expanduser(fresh)
    if fresh is not None:
        return os.path.expanduser(fresh)
    if legacy is not None:
        print(
            "warning: NOVA_SECRETS_DIR is deprecated; use BAWA_SECRETS_DIR",
            file=sys.stderr,
        )
        return os.path.expanduser(legacy)
    return os.path.join(BASE, "secrets")


def _publish_no_clobber(tmp: str, dest: str) -> None:
    """Atomically publish tmp at dest, refusing if dest exists.

    R05 r2c: the preflight lexists check in main() is not atomic — a
    destination created after the check was silently replaced by
    os.replace. os.link fails with EEXIST instead, so a destination
    that appears between the check and the publish is refused and the
    existing file is left untouched. tmp and dest are in the same
    directory, so the link cannot fail with EXDEV. tmp is unlinked
    after a successful link; if that unlink raises, the caller's
    finally still removes it and the error propagates while dest stays
    published (the directory-fsync failure below leaves dest published
    the same way, reporting it as a warning instead of propagating).
    """
    try:
        os.link(tmp, dest)
    except FileExistsError:
        raise SystemExit(
            "refusing to overwrite existing output file; remove it first"
        ) from None
    os.unlink(tmp)


def _read_key() -> bytes:
    raw = os.environ.get("BAWA_DATA_KEY")
    if raw:
        # F-37: a key in the process environment is visible to other
        # processes running as the same user (and to privileged local
        # processes). Name the variable, never the value.
        try:
            key = bytes.fromhex(raw.strip())
        except ValueError:
            # T41: an unusable env value must not hard-fail the recovery:
            # warn (naming only the variable) and fall through to the
            # prompt instead of aborting on a stale export.
            print(
                "warning: BAWA_DATA_KEY is not valid hex; ignoring it — "
                "use the prompt (unset the variable to silence this)",
                file=sys.stderr,
            )
        else:
            if len(key) == 32:
                print(
                    "warning: BAWA_DATA_KEY read from the process environment; "
                    "the key is visible to same-user and privileged local "
                    "processes — prefer the non-echoing prompt",
                    file=sys.stderr,
                )
                return key
            print(
                "warning: BAWA_DATA_KEY is not 32 bytes; ignoring it — "
                "use the prompt (unset the variable to silence this)",
                file=sys.stderr,
            )
    try:
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            key = bytes.fromhex(getpass.getpass("Bawa data key (hex): ").strip())
    except getpass.GetPassWarning:
        raise ValueError(
            "terminal echo cannot be disabled; refusing to read data key"
        ) from None
    if len(key) != 32:
        raise ValueError("data key must be exactly 32 bytes")
    return key


def decrypt(path: str, key: bytes) -> str:
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM

    try:
        # O_NONBLOCK (T43 c3a §2 / r2a Fix 3): without it a FIFO at the
        # path blocks the open forever with no writer; the fstat check
        # below then rejects it promptly as a non-regular file.
        fd = os.open(
            path,
            os.O_RDONLY
            | getattr(os, "O_NOFOLLOW", 0)
            | getattr(os, "O_NONBLOCK", 0),
        )
    except OSError as exc:
        if exc.errno in (errno.ELOOP, errno.EMLINK):
            raise ValueError("refusing symlinked encrypted artifact") from None
        raise

    try:
        if not stat.S_ISREG(os.fstat(fd).st_mode):
            raise ValueError("encrypted artifact is not a regular file")
        with os.fdopen(fd, "rb") as f:
            fd = -1  # The file object now owns the descriptor.
            data = f.read(65537)
    finally:
        if fd != -1:
            os.close(fd)

    if len(data) > 65536:
        raise ValueError("encrypted artifact too large")
    try:
        bundle = json.loads(data.decode("utf-8"))
    except ValueError as exc:
        # Includes JSONDecodeError and UnicodeDecodeError.
        raise ValueError("malformed encrypted artifact") from exc
    if not isinstance(bundle, dict):
        raise ValueError("malformed encrypted artifact")
    if bundle.get("alg") != "AES-256-GCM":
        raise ValueError("unsupported encryption algorithm")

    nonce_b64 = bundle.get("nonce_b64")
    ciphertext_b64 = bundle.get("ciphertext_b64")
    if (
        not isinstance(nonce_b64, str)
        or not isinstance(ciphertext_b64, str)
        or len(nonce_b64) > 24
        or len(ciphertext_b64) > 16384
    ):
        raise ValueError("malformed encrypted artifact")
    try:
        nonce = base64.b64decode(nonce_b64, validate=True)
        ciphertext = base64.b64decode(ciphertext_b64, validate=True)
    except (binascii.Error, ValueError, TypeError) as exc:
        raise ValueError("malformed encrypted artifact") from exc
    if len(nonce) != 12 or len(ciphertext) < 16:
        raise ValueError("malformed AES-GCM artifact")
    # T44-F10: a wrong key or tampered ciphertext raises
    # cryptography.exceptions.InvalidTag, which main() does not catch
    # (ValueError/OSError only) — it escaped as an unhandled traceback.
    # Map it to the same clean ValueError as every other refusal.
    from cryptography.exceptions import InvalidTag

    try:
        plain = AESGCM(key).decrypt(nonce, ciphertext, AAD)
    except InvalidTag:
        raise ValueError("seed bundle authentication failed") from None
    try:
        text = plain.decode("utf-8")
    except UnicodeDecodeError:
        raise ValueError("malformed recovered mnemonic") from None
    words = text.split()
    if len(words) not in (12, 15, 18, 21, 24):
        raise ValueError("recovered data does not look like a BIP-39 mnemonic")
    # F-38: word count alone does not establish a BIP-39 mnemonic.
    # Validate the English wordlist and the checksum (same validator as
    # make_wallet.py's assert_bundle_decrypts). Fail closed when the
    # validator library is unavailable rather than returning unvalidated
    # words.
    try:
        from bip_utils import Bip39Languages, Bip39MnemonicValidator
    except ImportError:
        raise ValueError(
            "BIP-39 validation unavailable: bip-utils is not installed; "
            "install requirements.txt"
        ) from None
    if not Bip39MnemonicValidator(Bip39Languages.ENGLISH).IsValid(text):
        raise ValueError(
            "recovered data is not a valid BIP-39 mnemonic (wordlist or checksum)"
        )
    return text


# Names this tool's mkstemp temporaries carry (prefix "bawa-seed-",
# suffix ".tmp"). Only files matching this pattern are ever removed
# as stale temporaries (M-03).
_OWN_TEMP_RE = re.compile(r"^bawa-seed-[A-Za-z0-9_]+\.tmp$")


def _remove_stale_own_temporaries(output_dir):
    """Remove stale plaintext temporaries left by earlier runs of this tool.

    Only files this tool can have created are removed: names matching
    ``bawa-seed-<mkstemp suffix>.tmp`` (the mkstemp prefix below),
    that are regular files (never symlinks) owned by the current user.
    Anything else in the directory — including the old ``seed-*.tmp``
    pattern from earlier versions and any operator file such as
    ``seed-notes.tmp`` — is left alone (M-03). Best-effort: a listing
    or unlink failure is ignored, never fatal to the recovery.
    """
    try:
        names = sorted(os.listdir(output_dir))
    except OSError:
        return
    for stale in names:
        if not _OWN_TEMP_RE.match(stale):
            continue
        stale_path = os.path.join(output_dir, stale)
        try:
            st = os.lstat(stale_path)
        except OSError:
            continue
        if not stat.S_ISREG(st.st_mode) or st.st_uid != os.getuid():
            continue
        try:
            os.unlink(stale_path)
            print(
                "warning: removed stale plaintext temporary "
                f"{stale_path} left by an interrupted run",
                file=sys.stderr,
            )
        except OSError:
            pass


def _assert_trusted_output_dir(output_dir):
    st = os.stat(output_dir)
    mode = st.st_mode
    if (mode & 0o022) and not (mode & 0o1000):
        raise SystemExit(
            "refusing non-sticky group/other-writable output directory"
        )
    if (mode & 0o022) and st.st_uid not in (os.getuid(), 0):
        raise SystemExit(
            "refusing group/other-writable output directory not owned by "
            "you or root; use a private directory"
        )


def main() -> int:
    parser = argparse.ArgumentParser(
        epilog="Key input: prefer the non-echoing prompt. BAWA_DATA_KEY "
        "read from the process environment is visible to same-user and "
        "privileged local processes; use it only on a trusted machine "
        "and clear it afterwards."
    )
    parser.add_argument(
        "path",
        nargs="?",
        default=None,
        help="encrypted bundle (default: <secrets dir>/seed.enc.json, "
        "where the secrets dir comes from BAWA_SECRETS_DIR, "
        "NOVA_SECRETS_DIR, or the repository-root secrets/)",
    )
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--stdout", action="store_true", help="write the mnemonic to stdout")
    group.add_argument("--output", help="write plaintext mnemonic to an atomic 0600 file")
    args = parser.parse_args()

    if args.output == "":
        parser.error("--output must not be empty")
    if args.output and os.path.islink(args.output):
        # NB: no os.path.exists() gate — islink() alone must catch dangling
        # symlinks too, otherwise a dangling symlink slips past this refusal
        # (os.link() would still not follow it, but the guard must mean
        # what it says).
        raise SystemExit("refusing symlinked output path")

    # T41: never silently destroy an existing file — a previous plaintext
    # recovery could be the operator's only copy. Checked up front (like
    # the symlink refusal) so a doomed run fails before the key prompt.
    if args.output and os.path.lexists(args.output):
        raise SystemExit(
            "refusing to overwrite existing output file; remove it first"
        )

    key = _read_key()
    # M-05: no path argument means the bundle in the resolved secrets
    # directory (BAWA_SECRETS_DIR / NOVA_SECRETS_DIR / repo default),
    # not a CWD-relative "secrets/seed.enc.json".
    mnemonic = decrypt(
        args.path
        if args.path is not None
        else os.path.join(resolve_secrets_dir(), "seed.enc.json"),
        key,
    )

    if args.output:
        output_dir = os.path.dirname(os.path.realpath(args.output))
        # T41: newly created parents must be private (mode 0o700), not
        # the makedirs default 0o777 & ~umask. Pre-existing directories
        # are left untouched (no chmod on a directory the operator owns).
        os.makedirs(output_dir, mode=0o700, exist_ok=True)
        # A run killed mid-write can leave a 0600 plaintext
        # bawa-seed-*.tmp behind (the finally cleanup below is bypassed
        # by a kill). Remove stale temporaries from earlier runs of
        # THIS tool only, warning about each. M-03: the old pattern
        # (any seed-*.tmp) deleted unrelated files — a seed-notes.tmp
        # in the output directory was removed by a recovery run that
        # never created it. Stale files from older versions, or from
        # any other tool, are left alone. 1E-F45: the trust assertion
        # runs FIRST — a refused run must not delete anything before
        # the refusal fires.
        _assert_trusted_output_dir(output_dir)
        _remove_stale_own_temporaries(output_dir)

        fd, tmp = tempfile.mkstemp(
            prefix="bawa-seed-", suffix=".tmp", dir=output_dir
        )
        published = False
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as f:
                os.fchmod(fd, 0o600)
                f.write(mnemonic + "\n")
                f.flush()
                os.fsync(f.fileno())
            # R05 r2c: atomic no-clobber publish (see _publish_no_clobber).
            # A destination that appeared after the up-front lexists
            # check is refused instead of silently replaced.
            _publish_no_clobber(tmp, args.output)
            published = True
            # T41: fsync the directory so the link survives power loss.
            # Durability (T43 r2a Fix 3): the link must be fsynced
            # into the output directory; a file fsync alone does not
            # commit the directory entry. If this fsync fails the file
            # is already installed — a warning reports that and the run
            # still succeeds; it does not pretend the write was rolled
            # back (a failed run would invite a re-run that the
            # no-clobber publish then refuses).
            dir_fd = os.open(output_dir, os.O_RDONLY)
            try:
                os.fsync(dir_fd)
            except OSError as exc:
                print(
                    "warning: directory fsync failed "
                    f"({exc}); {args.output} is installed but the "
                    "directory entry may not survive power loss",
                    file=sys.stderr,
                )
            finally:
                os.close(dir_fd)
        finally:
            if not published:
                try:
                    os.unlink(tmp)
                except FileNotFoundError:
                    pass

        print(f"recovered mnemonic written to {args.output} (0600)")
        return 0

    if args.stdout:
        print(mnemonic)
        return 0

    try:
        tty = open("/dev/tty", "w", encoding="utf-8")
    except OSError as exc:
        raise SystemExit("no controlling terminal; use --stdout or --output explicitly") from exc
    with tty:
        tty.write("Recovered BIP-39 mnemonic (do not copy into chat or source control):\n")
        tty.write(mnemonic + "\n")
        tty.flush()
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (ValueError, OSError) as exc:
        print("error: " + str(exc), file=sys.stderr)
        sys.exit(1)
