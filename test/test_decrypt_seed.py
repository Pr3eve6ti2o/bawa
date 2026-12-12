#!/usr/bin/env python3
"""Tests for tools/decrypt_seed.py BIP-39 validation (F-38) and the
environment-key warning (F-37).

Runnable with plain `python3 test/test_decrypt_seed.py` — no pytest, no
TTY, no network. Uses fresh random test keys only; no real wallet
material. The "abandon" x23 + "art" vector is the published BIP-39 test
mnemonic, never for funds.
"""
import base64
import contextlib
import io
import json
import os
import stat
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "tools"))

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from decrypt_seed import (
    _assert_trusted_output_dir,
    _publish_no_clobber,
    _read_key,
    decrypt,
    main,
    resolve_secrets_dir,
)

TOOLS_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "tools"))

_MNEMONIC_24 = " ".join(["abandon"] * 23 + ["art"])
_NON_WORD = " ".join(["abandon"] * 23 + ["zzzz"])
_BAD_CHECKSUM = " ".join(["abandon"] * 23 + ["about"])


def _write_bundle(plaintext, key, tmp):
    nonce = os.urandom(12)
    ct = AESGCM(key).encrypt(nonce, plaintext, b"nova-shop-seed-v1")
    bundle = {
        "alg": "AES-256-GCM",
        "nonce_b64": base64.b64encode(nonce).decode(),
        "ciphertext_b64": base64.b64encode(ct).decode(),
    }
    path = os.path.join(tmp, "seed.enc.json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(bundle, f)
    return path


class TestDecryptMnemonicValidation(unittest.TestCase):
    def test_valid_mnemonic_returned(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            self.assertEqual(decrypt(path, key), _MNEMONIC_24)

    def test_non_wordlist_word_refused(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_NON_WORD.encode("utf-8"), key, tmp)
            with self.assertRaises(ValueError):
                decrypt(path, key)

    def test_bad_checksum_refused(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_BAD_CHECKSUM.encode("utf-8"), key, tmp)
            with self.assertRaises(ValueError):
                decrypt(path, key)

    def test_wrong_word_count_refused(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(b"abandon abandon", key, tmp)
            with self.assertRaises(ValueError):
                decrypt(path, key)

    def test_wrong_key_refused_as_value_error(self):
        # T44-F10: a wrong key must raise the clean ValueError, not
        # leak cryptography's InvalidTag out of decrypt().
        key = os.urandom(32)
        wrong_key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            with self.assertRaises(ValueError):
                decrypt(path, wrong_key)

    def test_fifo_bundle_refused_promptly(self):
        # T43 c3a §2 / r2a Fix 3: without O_NONBLOCK a FIFO at the path
        # blocks the open forever with no writer; the fstat check must
        # refuse it as a non-regular file instead.
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            fifo = os.path.join(tmp, "seed.enc.json")
            os.mkfifo(fifo)
            with self.assertRaises(ValueError):
                decrypt(fifo, key)


class TestReadKey(unittest.TestCase):
    def test_env_key_warns_and_names_only_the_variable(self):
        key = os.urandom(32)
        buf = io.StringIO()
        with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
            with contextlib.redirect_stderr(buf):
                self.assertEqual(_read_key(), key)
        warning = buf.getvalue()
        self.assertIn("BAWA_DATA_KEY", warning)
        self.assertIn("prefer the non-echoing prompt", warning)
        self.assertNotIn(key.hex(), warning)

    def test_prompt_path_reads_without_warning(self):
        key = os.urandom(32)
        env = dict(os.environ)
        env.pop("BAWA_DATA_KEY", None)
        buf = io.StringIO()
        with mock.patch.dict(os.environ, env, clear=True):
            with mock.patch("getpass.getpass", return_value=key.hex()):
                with contextlib.redirect_stderr(buf):
                    self.assertEqual(_read_key(), key)
        self.assertEqual(buf.getvalue(), "")


class TestMainStdout(unittest.TestCase):
    def _run_cli(self, plaintext, key):
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(plaintext, key, tmp)
            env = dict(os.environ, BAWA_DATA_KEY=key.hex())
            result = subprocess.run(
                [sys.executable, os.path.join(TOOLS_DIR, "decrypt_seed.py"),
                 "--stdout", path],
                capture_output=True,
                text=True,
                env=env,
                timeout=30,
            )
            return result

    def test_stdout_valid_mnemonic_exits_zero(self):
        key = os.urandom(32)
        result = self._run_cli(_MNEMONIC_24.encode("utf-8"), key)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), _MNEMONIC_24)

    def test_stdout_bad_checksum_exits_one(self):
        key = os.urandom(32)
        result = self._run_cli(_BAD_CHECKSUM.encode("utf-8"), key)
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout, "")
        self.assertIn("not a valid BIP-39 mnemonic", result.stderr)

    def test_stdout_wrong_key_exits_one_without_traceback(self):
        # T44-F10: the CLI must report a clean error, never a traceback.
        key = os.urandom(32)
        wrong_key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            env = dict(os.environ, BAWA_DATA_KEY=wrong_key.hex())
            result = subprocess.run(
                [sys.executable, os.path.join(TOOLS_DIR, "decrypt_seed.py"),
                 "--stdout", path],
                capture_output=True,
                text=True,
                env=env,
                timeout=30,
            )
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout, "")
        self.assertNotIn("Traceback", result.stderr)
        self.assertIn("authentication failed", result.stderr)


class TestMainOutput(unittest.TestCase):
    """T41: --output writes a private file and refuses to clobber."""

    def _run_cli_output(self, plaintext, key, out_path, extra_env=None):
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(plaintext, key, tmp)
            env = dict(os.environ, BAWA_DATA_KEY=key.hex())
            if extra_env:
                env.update(extra_env)
            result = subprocess.run(
                [sys.executable, os.path.join(TOOLS_DIR, "decrypt_seed.py"),
                 "--output", out_path, path],
                capture_output=True,
                text=True,
                env=env,
                timeout=30,
            )
            return result

    def test_output_writes_0600_file(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            out_path = os.path.join(tmp, "recovered.txt")
            result = self._run_cli_output(_MNEMONIC_24.encode("utf-8"), key, out_path)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(stat.S_IMODE(os.stat(out_path).st_mode), 0o600)
            with open(out_path, encoding="utf-8") as f:
                self.assertEqual(f.read().strip(), _MNEMONIC_24)

    def test_output_refuses_existing_destination(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            out_path = os.path.join(tmp, "recovered.txt")
            with open(out_path, "w", encoding="utf-8") as f:
                f.write("previous recovery — must survive\n")
            result = self._run_cli_output(_MNEMONIC_24.encode("utf-8"), key, out_path)
            self.assertEqual(result.returncode, 1)
            with open(out_path, encoding="utf-8") as f:
                self.assertEqual(
                    f.read(), "previous recovery — must survive\n"
                )

    def test_output_refuses_symlink_destination(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            target = os.path.join(tmp, "target.txt")
            link = os.path.join(tmp, "link.txt")
            os.symlink(target, link)
            result = self._run_cli_output(_MNEMONIC_24.encode("utf-8"), key, link)
            self.assertEqual(result.returncode, 1)
            self.assertFalse(os.path.exists(target))

    def test_output_creates_private_parent_dirs(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            nested = os.path.join(tmp, "a", "b")
            out_path = os.path.join(nested, "recovered.txt")
            result = self._run_cli_output(_MNEMONIC_24.encode("utf-8"), key, out_path)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(stat.S_IMODE(os.stat(nested).st_mode), 0o700)

    def test_output_link_publish_is_no_clobber(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            out_path = os.path.join(output_dir, "recovered.txt")
            argv = ["decrypt_seed.py", "--output", out_path, bundle_path]
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
                    with mock.patch("os.link", side_effect=FileExistsError):
                        with self.assertRaises(SystemExit) as caught:
                            main()
            self.assertEqual(
                str(caught.exception),
                "refusing to overwrite existing output file; remove it first",
            )
            self.assertFalse(
                any(
                    name.startswith("bawa-seed-") and name.endswith(".tmp")
                    for name in os.listdir(output_dir)
                )
            )

    def test_output_link_publish_preserves_existing_destination_on_race(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            out_path = os.path.join(output_dir, "recovered.txt")
            with open(out_path, "w", encoding="utf-8") as fh:
                fh.write("previous recovery — must survive\n")
            argv = ["decrypt_seed.py", "--output", out_path, bundle_path]
            real_lexists = os.path.lexists
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
                    with mock.patch(
                        "os.path.lexists",
                        side_effect=lambda p: (
                            False if p == out_path else real_lexists(p)
                        ),
                    ):
                        with self.assertRaises(SystemExit) as caught:
                            main()
            self.assertEqual(
                str(caught.exception),
                "refusing to overwrite existing output file; remove it first",
            )
            with open(out_path, "r", encoding="utf-8") as fh:
                self.assertEqual(fh.read(), "previous recovery — must survive\n")
            self.assertFalse(
                any(
                    name.startswith("bawa-seed-") and name.endswith(".tmp")
                    for name in os.listdir(output_dir)
                )
            )

    def test_output_allows_self_owned_sticky_writable_directory(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            os.chmod(tmp, 0o1777)
            out_path = os.path.join(tmp, "recovered.txt")
            result = self._run_cli_output(_MNEMONIC_24.encode("utf-8"), key, out_path)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(stat.S_IMODE(os.stat(out_path).st_mode), 0o600)

    def test_directory_fsync_failure_warns_and_keeps_installed_file(self):
        # 1E-F45: the directory fsync is durability only — the file is
        # already installed when it runs. A failure warns naming the
        # installed file instead of failing as if the write was rolled
        # back. The file fsync (first call) succeeds; only the
        # directory fsync (second call) is made to fail.
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            out_path = os.path.join(output_dir, "recovered.txt")
            argv = ["decrypt_seed.py", "--output", out_path, bundle_path]
            calls = []
            real_fsync = os.fsync

            def fake_fsync(fd):
                calls.append(fd)
                if len(calls) == 2:
                    raise OSError("simulated directory fsync failure")
                return real_fsync(fd)

            err = io.StringIO()
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
                    with mock.patch("os.fsync", side_effect=fake_fsync):
                        with contextlib.redirect_stderr(err):
                            self.assertEqual(main(), 0)
            self.assertEqual(len(calls), 2)
            self.assertIn("directory fsync failed", err.getvalue())
            self.assertIn(out_path, err.getvalue())
            self.assertIn("is installed", err.getvalue())
            with open(out_path, encoding="utf-8") as f:
                self.assertEqual(f.read().strip(), _MNEMONIC_24)

    def test_trusted_output_dir_rejects_other_owned_writable_directory(self):
        other_uid = os.getuid() + 1
        self.assertNotIn(other_uid, (os.getuid(), 0))
        fake_stat = mock.Mock(st_mode=0o41777, st_uid=other_uid)
        with mock.patch("os.stat", return_value=fake_stat):
            with self.assertRaises(SystemExit) as caught:
                _assert_trusted_output_dir("output")
        self.assertEqual(
            str(caught.exception),
            "refusing group/other-writable output directory not owned by you or root; "
            "use a private directory",
        )

    def test_trusted_output_dir_allows_self_owned_writable_directory(self):
        fake_stat = mock.Mock(st_mode=0o41777, st_uid=os.getuid())
        with mock.patch("os.stat", return_value=fake_stat):
            _assert_trusted_output_dir("output")

    def test_trusted_output_dir_allows_root_owned_writable_directory(self):
        fake_stat = mock.Mock(st_mode=0o41777, st_uid=0)
        with mock.patch("os.stat", return_value=fake_stat):
            _assert_trusted_output_dir("output")

    def test_trusted_output_dir_rejects_non_sticky_writable_directory(self):
        other_uid = os.getuid() + 1
        self.assertNotIn(other_uid, (os.getuid(), 0))
        fake_stat = mock.Mock(st_mode=0o40775, st_uid=other_uid)
        with mock.patch("os.stat", return_value=fake_stat):
            with self.assertRaises(SystemExit) as caught:
                _assert_trusted_output_dir("output")
        self.assertEqual(
            str(caught.exception),
            "refusing non-sticky group/other-writable output directory",
        )

    def test_trusted_output_dir_allows_private_directory(self):
        fake_stat = mock.Mock(st_mode=0o40700, st_uid=os.getuid())
        with mock.patch("os.stat", return_value=fake_stat):
            _assert_trusted_output_dir("output")


class TestPublishNoClobber(unittest.TestCase):
    """R05 r2c: the --output publish is atomic no-clobber, not os.replace."""

    def test_publishes_when_destination_absent(self):
        with tempfile.TemporaryDirectory() as tmp:
            src = os.path.join(tmp, "seed-.tmp")
            dest = os.path.join(tmp, "recovered.txt")
            with open(src, "w", encoding="utf-8") as f:
                f.write("recovered words\n")
            _publish_no_clobber(src, dest)
            self.assertFalse(os.path.exists(src))
            with open(dest, encoding="utf-8") as f:
                self.assertEqual(f.read(), "recovered words\n")

    def test_refuses_destination_that_appeared_after_preflight(self):
        with tempfile.TemporaryDirectory() as tmp:
            src = os.path.join(tmp, "seed-.tmp")
            dest = os.path.join(tmp, "recovered.txt")
            with open(src, "w", encoding="utf-8") as f:
                f.write("new recovery\n")
            with open(dest, "w", encoding="utf-8") as f:
                f.write("previous recovery — must survive\n")
            with self.assertRaises(SystemExit):
                _publish_no_clobber(src, dest)
            with open(dest, encoding="utf-8") as f:
                self.assertEqual(
                    f.read(), "previous recovery — must survive\n"
                )
            self.assertTrue(os.path.exists(src))


class TestDecryptTamperAndSize(unittest.TestCase):
    """T41: tampering and oversized bundles are refused."""

    def test_tampered_ciphertext_rejected(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            with open(path, encoding="utf-8") as f:
                bundle = json.load(f)
            ct = bytearray(base64.b64decode(bundle["ciphertext_b64"]))
            ct[0] ^= 0xFF
            bundle["ciphertext_b64"] = base64.b64encode(bytes(ct)).decode()
            with open(path, "w", encoding="utf-8") as f:
                json.dump(bundle, f)
            with self.assertRaises(ValueError):
                decrypt(path, key)

    def test_oversized_bundle_rejected(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "seed.enc.json")
            with open(path, "w", encoding="utf-8") as f:
                f.write("x" * 70000)
            with self.assertRaises(ValueError):
                decrypt(path, key)

    def test_symlinked_bundle_rejected(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            real = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            link = os.path.join(tmp, "link.json")
            os.symlink(real, link)
            with self.assertRaises(ValueError):
                decrypt(link, key)


class TestReadKeyInvalidEnv(unittest.TestCase):
    """T41: an unusable env key falls through to the prompt."""

    def test_invalid_hex_env_falls_through_to_prompt(self):
        key = os.urandom(32)
        buf = io.StringIO()
        with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": "not-hex!!"}):
            with mock.patch("getpass.getpass", return_value=key.hex()):
                with contextlib.redirect_stderr(buf):
                    self.assertEqual(_read_key(), key)
        self.assertIn("BAWA_DATA_KEY", buf.getvalue())
        self.assertIn("ignoring it", buf.getvalue())

    def test_wrong_length_env_falls_through_to_prompt(self):
        key = os.urandom(32)
        buf = io.StringIO()
        with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": "abcd"}):
            with mock.patch("getpass.getpass", return_value=key.hex()):
                with contextlib.redirect_stderr(buf):
                    self.assertEqual(_read_key(), key)
        self.assertIn("not 32 bytes", buf.getvalue())


class TestStaleTemporaryCleanup(unittest.TestCase):
    """M-03: --output cleans up only temporaries this tool created."""

    def _run_output(self, tmp, out_path):
        key = os.urandom(32)
        bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
        output_dir = os.path.dirname(out_path)
        argv = ["decrypt_seed.py", "--output", out_path, bundle_path]
        err = io.StringIO()
        with mock.patch.object(sys, "argv", argv):
            with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
                with contextlib.redirect_stderr(err):
                    self.assertEqual(main(), 0)
        return err.getvalue()

    def test_unrelated_seed_tmp_files_survive(self):
        with tempfile.TemporaryDirectory() as tmp:
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            for name in ("seed-notes.tmp", "seed-abc.tmp"):
                with open(os.path.join(output_dir, name), "w") as f:
                    f.write("unrelated — must survive\n")
            out_path = os.path.join(output_dir, "recovered.txt")
            self._run_output(tmp, out_path)
            for name in ("seed-notes.tmp", "seed-abc.tmp"):
                path = os.path.join(output_dir, name)
                self.assertTrue(os.path.exists(path), path)
                with open(path) as f:
                    self.assertEqual(f.read(), "unrelated — must survive\n")

    def test_own_stale_temporary_is_removed(self):
        with tempfile.TemporaryDirectory() as tmp:
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            stale = os.path.join(output_dir, "bawa-seed-ABCDEFGH.tmp")
            with open(stale, "w") as f:
                f.write("stale plaintext from an interrupted run\n")
            out_path = os.path.join(output_dir, "recovered.txt")
            stderr = self._run_output(tmp, out_path)
            self.assertFalse(os.path.exists(stale))
            self.assertIn("removed stale plaintext temporary", stderr)

    def test_refused_run_leaves_stale_temporary_alone(self):
        # 1E-F45: the trust assertion runs before the stale cleanup,
        # so a run refused for an untrusted output directory deletes
        # nothing on its way out.
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, tmp)
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o777)
            os.chmod(output_dir, 0o777)  # mkdir mode is masked by umask
            stale = os.path.join(output_dir, "bawa-seed-ABCDEFGH.tmp")
            with open(stale, "w") as f:
                f.write("stale plaintext from an interrupted run\n")
            out_path = os.path.join(output_dir, "recovered.txt")
            argv = ["decrypt_seed.py", "--output", out_path, bundle_path]
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(os.environ, {"BAWA_DATA_KEY": key.hex()}):
                    with self.assertRaises(SystemExit) as caught:
                        main()
            self.assertEqual(
                str(caught.exception),
                "refusing non-sticky group/other-writable output directory",
            )
            self.assertTrue(os.path.exists(stale))
            with open(stale) as f:
                self.assertEqual(f.read(), "stale plaintext from an interrupted run\n")

    def test_symlinked_own_pattern_name_is_not_unlinked(self):
        with tempfile.TemporaryDirectory() as tmp:
            output_dir = os.path.join(tmp, "output")
            os.mkdir(output_dir, 0o700)
            victim = os.path.join(output_dir, "victim.txt")
            with open(victim, "w") as f:
                f.write("victim — must survive\n")
            link = os.path.join(output_dir, "bawa-seed-LINKED123.tmp")
            os.symlink(victim, link)
            out_path = os.path.join(output_dir, "recovered.txt")
            self._run_output(tmp, out_path)
            self.assertTrue(os.path.islink(link))
            with open(victim) as f:
                self.assertEqual(f.read(), "victim — must survive\n")


class TestResolveSecretsDir(unittest.TestCase):
    """M-05: the default bundle path honours the secrets directory."""

    def test_bawa_secrets_dir_selects_bundle(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            secrets = os.path.join(tmp, "secrets")
            os.mkdir(secrets)
            bundle_path = _write_bundle(_MNEMONIC_24.encode("utf-8"), key, secrets)
            self.assertEqual(
                os.path.basename(bundle_path), "seed.enc.json"
            )
            argv = ["decrypt_seed.py", "--stdout"]
            out, err = io.StringIO(), io.StringIO()
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(
                    os.environ,
                    {"BAWA_DATA_KEY": key.hex(), "BAWA_SECRETS_DIR": secrets},
                    clear=False,
                ):
                    with contextlib.redirect_stdout(out):
                        with contextlib.redirect_stderr(err):
                            self.assertEqual(main(), 0)
            self.assertEqual(out.getvalue().strip(), _MNEMONIC_24)

    def test_nova_secrets_dir_selects_bundle_with_warning(self):
        key = os.urandom(32)
        with tempfile.TemporaryDirectory() as tmp:
            secrets = os.path.join(tmp, "secrets")
            os.mkdir(secrets)
            _write_bundle(_MNEMONIC_24.encode("utf-8"), key, secrets)
            argv = ["decrypt_seed.py", "--stdout"]
            out, err = io.StringIO(), io.StringIO()
            env = dict(os.environ, BAWA_DATA_KEY=key.hex())
            env.pop("BAWA_SECRETS_DIR", None)
            env["NOVA_SECRETS_DIR"] = secrets
            with mock.patch.object(sys, "argv", argv):
                with mock.patch.dict(os.environ, env, clear=True):
                    with contextlib.redirect_stdout(out):
                        with contextlib.redirect_stderr(err):
                            self.assertEqual(main(), 0)
            self.assertEqual(out.getvalue().strip(), _MNEMONIC_24)
            self.assertIn("NOVA_SECRETS_DIR is deprecated", err.getvalue())

    def test_conflicting_secrets_dirs_refuse(self):
        with self.assertRaises(SystemExit):
            resolve_secrets_dir(
                {"BAWA_SECRETS_DIR": "/tmp/a", "NOVA_SECRETS_DIR": "/tmp/b"}
            )

    def test_neither_uses_repo_default(self):
        repo_root = os.path.realpath(
            os.path.join(os.path.dirname(__file__), "..")
        )
        self.assertEqual(
            resolve_secrets_dir({}),
            os.path.join(repo_root, "secrets"),
        )


if __name__ == "__main__":
    unittest.main()
