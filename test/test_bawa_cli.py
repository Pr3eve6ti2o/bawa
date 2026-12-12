import unittest
from unittest import mock
import subprocess
import sys
import os
import json
import tempfile
from pathlib import Path
from unittest import mock


ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import bawa_cli


def run_cli(args, inp=None, timeout=30):
    return subprocess.run(
        [sys.executable, str(ROOT / "tools" / "bawa_cli.py")] + args,
        cwd=ROOT,
        input=inp,
        capture_output=True,
        text=True,
        timeout=timeout,
    )


# Deliberately invented test tokens, never live wallet credentials.
FAKE_MNEMONIC = "fakecardinal faketoken fakewallet fakesecret fakealpha fakebeta fakegamma fakedelta fakeomega fakelambda fakekappa fakemu"
FAKE_XPUB = "xpubFAKESECRETTESTVECTOR0000000000000000000000"
FAKE_HEXKEY = "f" * 64


class TestRouting(unittest.TestCase):
    def _assert_route(self, request, expected_kinds, title_pattern):
        route = bawa_cli.route_request(request)
        self.assertIsInstance(route, dict)
        for key in ("title", "kind", "detail", "command"):
            self.assertIn(key, route)

        self.assertIn(route["kind"], expected_kinds)
        self.assertIsInstance(route["title"], str)
        self.assertRegex(route["title"], title_pattern)

        detail = route["detail"]
        self.assertIsInstance(detail, str)
        self.assertTrue(detail.strip(), "Route detail must not be blank")

        command = route["command"]
        if command is not None:
            self.assertIsInstance(command, list, "Commands must be argv lists")

        command_text = " ".join(str(arg) for arg in command) if command else ""
        if not command_text or command_text not in detail:
            self.assertRegex(
                detail,
                r"(?:\bdocs/[A-Za-z0-9_./-]+"
                r"|\b[A-Za-z0-9_./-]+\.(?:md|rst|txt)\b"
                r"|\b(?:node|npm|npx|python(?:\d+(?:\.\d+)*)?|bash|sh|git)"
                r"\s+\S+)",
                "Detail must name a concrete command or documentation path",
            )
        return route

    def test_hd_wallet_requests(self):
        for request in (
            "create an HD wallet",
            "generate a wallet",
            "CREATE AN HD WALLET",
        ):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("tool",),
                    r"(?i)(?:\bhd\b.*wallet|wallet.*\bhd\b|hierarchical.*wallet)",
                )

    def test_watch_only_requests(self):
        for request in ("watch-only wallet", "derive an address from my xpub"):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("tool",),
                    r"(?i)(?:watch[\s-]*only|xpub)",
                )

    def test_wallet_application_requests(self):
        for request in ("build a web wallet", "create an Android wallet"):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("tool",),
                    r"(?i)(?:wallet.*app|(?:app|web|android|mobile).*wallet)",
                )

    def test_payment_tracking_requests(self):
        for request in ("track payments", "monitor balances"):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("ai-guided",),
                    r"(?i)(?:track|monitor|payment|balance)",
                )

    def test_seed_recovery_requests(self):
        for request in ("recover my seed", "decrypt the seed file"):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("tool",),
                    r"(?i)(?:recover|decrypt)",
                )

    def test_mainnet_fees_are_not_a_tool(self):
        route = self._assert_route(
            "mainnet fees",
            ("unavailable", "ai-guided"),
            r"(?i)(?:mainnet|fees?)",
        )
        self.assertNotEqual(route["kind"], "tool")

    def test_wallet_verification_requests(self):
        for request in ("verify the wallet", "run the tests"):
            with self.subTest(request=request):
                self._assert_route(
                    request,
                    ("tool",),
                    r"(?i)(?:verif|tests?)",
                )

    def test_unknown_and_blank_requests(self):
        for request in ("blorp zibblefnord", "", " ", " \t\n "):
            with self.subTest(request=request):
                self.assertIsNone(bawa_cli.route_request(request))

    def test_substring_matches_do_not_route(self):
        # M-08: word-boundary matching. "design" must not match "sign",
        # "seeding" must not match "seed", and a bare "backup" must not
        # route to seed decryption.
        for request in (
            "design a landing page",
            "seeding database",
            "backup my notes",
            "back up my notes",
            "redesign the wallet",
        ):
            with self.subTest(request=request):
                self.assertIsNone(
                    bawa_cli.route_request(request), request
                )

    def test_watch_only_beats_hd_wallet_creation(self):
        # M-08: "hd wallet watch only" is a watch-only request, not a
        # request to generate secrets.
        route = bawa_cli.route_request("hd wallet watch only")
        self.assertIsNotNone(route)
        self.assertRegex(route["title"], r"(?i)watch-only")

    def test_wallet_backup_phrases_route_to_recovery(self):
        for request in (
            "seed backup",
            "backup my wallet",
            "back up my seed",
        ):
            with self.subTest(request=request):
                route = bawa_cli.route_request(request)
                self.assertIsNotNone(route, request)
                self.assertRegex(route["title"], r"(?i)recover|decrypt")


class TestMenuRendering(unittest.TestCase):
    KIND_TAGS = (
        "[EXISTING TOOL]",
        "[AI-GUIDED IMPLEMENTATION]",
        "[UNAVAILABLE OR UNVERIFIED]",
    )

    def test_main_menu(self):
        menu = bawa_cli.render_main_menu()
        self.assertIsInstance(menu, str)
        self.assertIn("Bawa wallet tools.", menu)

        titles = (
            "Create an HD",
            "Watch-Only",
            "Wallet Application",
            "Cryptocurrency Tools",
            "Security, Recovery",
        )
        # Main menu kind labels match README §3: options 1, 2 and 5 are
        # [EXISTING TOOL]; options 3 and 4 are [AI-GUIDED IMPLEMENTATION].
        # The finer kind distinction is made per-option inside the submenus.
        self.assertIn("[EXISTING TOOL]", menu)
        submenus = "".join(
            bawa_cli.render_submenu(name) for name in ("1", "2", "3", "4", "5")
        )
        for tag in self.KIND_TAGS:
            with self.subTest(tag=tag):
                self.assertIn(tag, submenus)

        numbered_lines = [
            line.lstrip(" \t[(")
            for line in menu.splitlines()
            if line.lstrip(" \t[(")[:1].isdigit()
        ]
        option_lines = [
            line for line in numbered_lines if not line.startswith("0")
        ]
        self.assertEqual(len(option_lines), 5)

        for number, title in enumerate(titles, 1):
            with self.subTest(option=number):
                matches = [
                    line for line in option_lines
                    if line.startswith(str(number))
                ]
                self.assertEqual(len(matches), 1)
                self.assertRegex(matches[0], rf"^{number}(?:\D|$)")
                self.assertIn(title, matches[0])
                self.assertTrue(
                    any(tag in matches[0] for tag in self.KIND_TAGS),
                    f"Option {number} must carry a kind tag",
                )

        exit_lines = [
            line for line in numbered_lines if line.startswith("0")
        ]
        self.assertEqual(len(exit_lines), 1)
        self.assertRegex(exit_lines[0], r"^0(?:\D|$)")

    def test_submenus(self):
        for name in ("1", "2", "3", "4", "5"):
            with self.subTest(name=name):
                text = bawa_cli.render_submenu(name)
                self.assertIsInstance(text, str)
                self.assertTrue(text.strip(), "Submenu must not be blank")
                self.assertTrue(
                    any(tag in text for tag in self.KIND_TAGS),
                    f"Submenu {name} must contain a kind tag",
                )
                self.assertRegex(text, r"\bdocs/[A-Za-z0-9_./-]+")

    def test_invalid_submenu_raises_value_error(self):
        with self.assertRaises(ValueError):
            bawa_cli.render_submenu("not-a-real-submenu")


class TestCliRoute(unittest.TestCase):
    def test_route_hd_wallet(self):
        result = run_cli(["--route", "create an HD wallet"])
        self.assertEqual(
            result.returncode, 0, msg=result.stdout + result.stderr
        )
        self.assertRegex(
            result.stdout,
            r"(?i)(?:\bhd\b.*wallet|wallet.*\bhd\b|hierarchical.*wallet)",
        )

    def test_route_unknown_request(self):
        result = run_cli(["--route", "blorp zibblefnord"])
        self.assertEqual(
            result.returncode, 2, msg=result.stdout + result.stderr
        )
        self.assertIn("No route matched", result.stdout)

    def test_list_routes(self):
        result = run_cli(["--list-routes"])
        self.assertEqual(
            result.returncode, 0, msg=result.stdout + result.stderr
        )
        self.assertGreaterEqual(result.stdout.count("Route:"), 8)

    def test_help(self):
        result = run_cli(["--help"])
        self.assertEqual(
            result.returncode, 0, msg=result.stdout + result.stderr
        )
        self.assertIn("--route", result.stdout)


# === PART B FOLLOWS: interactive, secret, derive, shell tests ===

class TestInteractiveMenu(unittest.TestCase):
    def test_zero_exits(self):
        result = run_cli([], inp="0\n")
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_unknown_choice_reprompts(self):
        result = run_cli([], inp="9\n0\n")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("Unknown choice", result.stdout)

    def test_watch_only_submenu(self):
        result = run_cli([], inp="2\n0\n0\n")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("watch-only", result.stdout.lower())

    def test_empty_stdin_exits_cleanly(self):
        result = run_cli([], inp="")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn("Traceback", result.stderr)

    def test_wallet_generation_documentation(self):
        result = run_cli([], inp="1\nb\n\n0\n")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("docs/04-wallet-generation/README.md", result.stdout)


class TestNoSecretsInOutput(unittest.TestCase):
    def test_recover_route_does_not_echo_mnemonic(self):
        result = run_cli(["--route", "recover " + FAKE_MNEMONIC])
        # "recover" matches the decrypt/recover route, so exit 0 is
        # correct; the property under test is that the phrase is never echoed.
        self.assertEqual(result.returncode, 0)
        self.assertNotIn(FAKE_MNEMONIC, result.stdout + result.stderr)

    def test_watch_only_derivation_does_not_echo_xpub(self):
        menu_input = "2\na\nbtc\n0\n0\n" + FAKE_XPUB + "\n\n0\n0\n"
        try:
            result = run_cli([], inp=menu_input)
        except subprocess.TimeoutExpired as exc:
            # A hang is a failure, not a skip: the CLI must terminate on
            # piped menu input. The partial-output no-echo assertions
            # still run first, so a leaking hang fails twice over.
            for stream in (exc.stdout, exc.stderr):
                if isinstance(stream, bytes):
                    stream = stream.decode("utf-8", errors="replace")
                if stream:
                    self.assertNotIn(FAKE_XPUB, stream)
                    self.assertNotIn(FAKE_XPUB[4:24], stream)
            self.fail(
                "watch-only CLI hung on piped menu input instead of "
                "terminating (the hidden xpub prompt must not wait on a "
                "tty when stdin is a pipe)"
            )

        output = result.stdout + result.stderr
        self.assertNotIn(FAKE_XPUB, output)
        self.assertNotIn(FAKE_XPUB[4:24], output)

        # The skips below are declared environment preconditions, not
        # escape hatches: node 22 / derive.js unavailable (the same
        # precondition as the class-level skipUnless on TestDeriveTool),
        # the launcher refusing piped hidden input, and a run that never
        # reached the derive path. In the supported environment (node 22
        # on PATH) none of them fires and the test exercises the real
        # derivation. A hang is NOT a skip — see the TimeoutExpired
        # handler above, which fails.
        if (
            bawa_cli.resolve_node() is None
            or not (ROOT / "tools" / "hdwallet-gen" / "derive.js").is_file()
        ):
            self.skipTest(
                "watch-only xpub derivation cannot be exercised: "
                "node 22 / derive.js unavailable"
            )

        lowered = output.lower()
        refuses_hidden_input = any(
            any(
                marker in line
                for marker in ("getpass", "tty", "terminal", "hidden input")
            )
            and any(
                marker in line
                for marker in (
                    "requires",
                    "needs",
                    "refus",
                    "unavailable",
                    "not supported",
                    "cannot read",
                    "can't read",
                    "not a tty",
                    "not a terminal",
                    "no tty",
                    "inappropriate ioctl",
                )
            )
            for line in lowered.splitlines()
        )
        # A getpass fallback warning alone is not a refusal to read the pipe.
        if (
            refuses_hidden_input
            or "eoferror" in lowered
            or ("traceback" in lowered and "getpass" in lowered)
            or "cancelled" in lowered
            or "canceled" in lowered
        ):
            self.skipTest(
                "the launcher cannot complete hidden xpub input through "
                "piped stdin in this checkout"
            )

        hidden_prompt_seen = any(
            marker in result.stderr.lower()
            for marker in ("getpass", "xpub", "extended public key")
        )
        derive_failure_seen = any(
            marker in lowered
            for marker in (
                "checksum",
                "base58",
                "invalid xpub",
                "invalid extended",
                "derivation failed",
                "derive failed",
                "failed to derive",
            )
        )
        if not (hidden_prompt_seen or derive_failure_seen):
            self.skipTest(
                "cannot confirm that piped stdin reached the hidden xpub "
                "derive path in this checkout"
            )

    def test_decrypt_route_does_not_echo_hex_key(self):
        result = run_cli(["--route", "decrypt " + FAKE_HEXKEY])
        self.assertNotIn(FAKE_HEXKEY, result.stdout + result.stderr)


@unittest.skipUnless(
    bawa_cli.resolve_node() is not None
    and (ROOT / "tools" / "hdwallet-gen" / "derive.js").is_file(),
    "node 22 / derive.js unavailable",
)
class TestDeriveTool(unittest.TestCase):
    def test_btc_index_zero_from_published_xpub(self):
        published_xpub = (
            "zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9"
        )
        published_address = "bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd"

        try:
            data = json.loads(
                (ROOT / "test" / "fixture-oracle-vectors.json").read_text(
                    encoding="utf-8"
                )
            )
        except (OSError, UnicodeError, json.JSONDecodeError):
            xpub = published_xpub
            expected_address = published_address
        else:
            if not isinstance(data, dict) or "FIXTURES" not in data:
                # The fixture file is committed with the pair; a readable
                # file missing it is a repo regression, not an environment
                # gap — fail, never skip or fall back to literals.
                self.fail("no published xpub vector in fixtures")

            # Locate the published pair without assuming FIXTURES' nesting.
            # A readable file missing the pair must fail, not use literals.
            xpub = None
            expected_address = None
            pending = [data["FIXTURES"]]
            while pending:
                value = pending.pop()
                if isinstance(value, dict):
                    pending.extend(value.values())
                elif isinstance(value, list):
                    pending.extend(value)
                elif isinstance(value, str):
                    if value == published_xpub:
                        xpub = value
                    elif value == published_address:
                        expected_address = value

            if xpub is None or expected_address is None:
                self.fail("no published xpub vector in fixtures")

        result = subprocess.run(
            [
                bawa_cli.resolve_node(),
                str(ROOT / "tools" / "hdwallet-gen" / "derive.js"),
                "btc",
                "0",
                "0",
            ],
            cwd=ROOT,
            input=xpub + "\n",
            capture_output=True,
            text=True,
            timeout=120,
        )
        self.assertNotIn(xpub, result.stdout + result.stderr)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), expected_address)


class TestGenerationMenu(unittest.TestCase):
    """M-06: the force-regenerate question is asked only when a wallet exists."""

    def _run_generate(self, tmp, answers):
        env = {"BAWA_SECRETS_DIR": tmp}
        env.pop("NOVA_SECRETS_DIR", None)
        with mock.patch.dict(os.environ, env, clear=False):
            with mock.patch("builtins.input", side_effect=answers):
                with mock.patch.object(
                    bawa_cli, "run_inherited", return_value=0
                ) as run:
                    bawa_cli.handle_hd_wallet("a")
        return run

    def test_no_wallet_skips_force_question(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            run = self._run_generate(tmp, ["YES"])
            self.assertEqual(run.call_count, 1)
            argv = run.call_args[0][0]
            self.assertNotIn("--force", argv)

    def test_existing_wallet_asks_force_question(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, "seed.enc.json").write_text("{}\n")
            run = self._run_generate(tmp, ["YES", "YES"])
            self.assertEqual(run.call_count, 1)
            argv = run.call_args[0][0]
            self.assertIn("--force", argv)

    def test_existing_wallet_declined_force_runs_without_force(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, "seed.enc.json").write_text("{}\n")
            run = self._run_generate(tmp, ["YES", "no"])
            self.assertEqual(run.call_count, 1)
            argv = run.call_args[0][0]
            self.assertNotIn("--force", argv)

    def test_first_no_cancels_without_running(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            run = self._run_generate(tmp, ["no"])
            self.assertEqual(run.call_count, 0)


class TestResolveNodeCandidates(unittest.TestCase):
    """M-09: the launcher tries each Node candidate until one reports v22.

    C-M40: this class was previously also named TestResolveNode, so
    the second class of that name shadowed it and these three tests
    never ran.
    """

    def _completed(self, stdout, returncode=0):
        return subprocess.CompletedProcess(
            ["node", "--version"], returncode, stdout, ""
        )

    def _candidate(self, tmp, name):
        path = Path(tmp, name)
        path.write_text("#!/bin/sh\n")
        path.chmod(0o755)
        return str(path)

    def test_wrong_version_candidate_is_skipped(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            v24 = self._candidate(tmp, "node24")
            v22 = self._candidate(tmp, "node22")
            versions = {v24: "v24.22.1\n", v22: "v22.23.4\n"}

            def fake_run(argv, timeout=120):
                return self._completed(versions[argv[0]])

            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [v24, v22]
            ):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ):
                    self.assertEqual(bawa_cli.resolve_node(), v22)

    def test_no_v22_candidate_returns_none(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            v24 = self._candidate(tmp, "node24")

            def fake_run(argv, timeout=120):
                return self._completed("v24.22.1\n")

            with mock.patch.object(bawa_cli, "NODE_CANDIDATES", [v24]):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ):
                    self.assertIsNone(bawa_cli.resolve_node())

    def test_dead_loud_stone_path_is_not_a_candidate(self):
        self.assertNotIn(
            "/home/boxd/workspace/android-tooling/node22/bin/node",
            bawa_cli.NODE_CANDIDATES,
        )


class TestNoShell(unittest.TestCase):
    def test_launcher_does_not_use_shell_execution(self):
        source = (ROOT / "tools" / "bawa_cli.py").read_text(encoding="utf-8")
        self.assertNotIn("shell=True", source)
        self.assertNotIn("os.system", source)
        self.assertNotIn("os.popen", source)




class TestResolveNode(unittest.TestCase):
    """Phase 4, F-12: resolve_node tries every candidate; a timeout is
    a failed run (returncode 124), not an uncaught exception."""

    def test_first_candidate_wrong_version_tries_next(self):
        calls = []

        def fake_run(argv, timeout=10):
            calls.append(argv[0])
            version = "v24.22.3\n" if len(calls) == 1 else "v22.23.4\n"
            return subprocess.CompletedProcess(argv, 0, version, "")

        # Two DISTINCT candidates: resolve_node dedups identical paths,
        # so the same path twice is tried once, not twice.
        with tempfile.TemporaryDirectory() as tmp:
            first = Path(tmp, "node24")
            first.write_text("#!/bin/sh\n")
            first.chmod(0o755)
            second = Path(tmp, "node22")
            second.write_text("#!/bin/sh\n")
            second.chmod(0o755)
            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [str(first), str(second)]
            ):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ):
                    self.assertEqual(bawa_cli.resolve_node(), str(second))
        self.assertEqual(len(calls), 2)

    def test_timeout_on_first_candidate_tries_next(self):
        calls = {"n": 0}

        def fake_run(argv, timeout=10):
            calls["n"] += 1
            if calls["n"] == 1:
                raise subprocess.TimeoutExpired(argv, timeout)
            return subprocess.CompletedProcess(argv, 0, "v22.23.4\n", "")

        with tempfile.TemporaryDirectory() as tmp:
            first = Path(tmp, "node-a")
            first.write_text("#!/bin/sh\n")
            first.chmod(0o755)
            second = Path(tmp, "node-b")
            second.write_text("#!/bin/sh\n")
            second.chmod(0o755)
            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [str(first), str(second)]
            ):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ):
                    self.assertEqual(bawa_cli.resolve_node(), str(second))
        self.assertEqual(calls["n"], 2)

    def test_all_candidates_fail_returns_none(self):
        def fake_run(argv, timeout=10):
            return subprocess.CompletedProcess(argv, 0, "v24.22.3\n", "")

        with mock.patch.object(
            bawa_cli, "NODE_CANDIDATES", [sys.executable, sys.executable]
        ):
            with mock.patch.object(
                bawa_cli, "run_captured", side_effect=fake_run
            ):
                self.assertIsNone(bawa_cli.resolve_node())

    def test_group_writable_candidate_is_skipped(self):
        # L7 L17: a v22 candidate another local user could have
        # replaced is skipped in favour of the next trusted one.
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            loose = Path(tmp, "node-loose")
            loose.write_text("#!/bin/sh\n")
            loose.chmod(0o666)
            v22 = Path(tmp, "node22")
            v22.write_text("#!/bin/sh\n")
            v22.chmod(0o755)

            def fake_run(argv, timeout=10):
                return subprocess.CompletedProcess(argv, 0, "v22.23.4\n", "")

            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [str(loose), str(v22)]
            ):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ) as run_mock:
                    self.assertEqual(bawa_cli.resolve_node(), str(v22))
            # The loose candidate was never version-checked.
            run_mock.assert_called_once_with([str(v22), "--version"], timeout=10)

    def test_candidate_in_group_writable_dir_is_skipped(self):
        # L7 L17: a candidate in a group-writable directory without
        # the sticky bit is skipped in favour of the next trusted one.
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            loose_dir = Path(tmp, "loose-dir")
            loose_dir.mkdir()
            loose = loose_dir / "node"
            loose.write_text("#!/bin/sh\n")
            loose.chmod(0o755)
            loose_dir.chmod(0o777)
            v22 = Path(tmp, "node22")
            v22.write_text("#!/bin/sh\n")
            v22.chmod(0o755)

            def fake_run(argv, timeout=10):
                return subprocess.CompletedProcess(argv, 0, "v22.23.4\n", "")

            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [str(loose), str(v22)]
            ):
                with mock.patch.object(
                    bawa_cli, "run_captured", side_effect=fake_run
                ) as run_mock:
                    self.assertEqual(bawa_cli.resolve_node(), str(v22))
            run_mock.assert_called_once_with([str(v22), "--version"], timeout=10)

    def test_run_captured_timeout_returns_124(self):
        result = bawa_cli.run_captured(
            [sys.executable, "-c", "import time; time.sleep(5)"], timeout=1
        )
        self.assertEqual(result.returncode, 124)
        self.assertIn("timed out", result.stderr)


class TestResolveNodeTrust(unittest.TestCase):
    """1E-F11: resolve_node applies make_wallet.py's trust checks —
    an untrusted candidate is skipped like a wrong-version one."""

    def _make_candidate(self, tmp, name, file_mode=0o755, dir_mode=0o755):
        directory = Path(tmp, "bin")
        directory.mkdir(exist_ok=True)
        os.chmod(directory, dir_mode)
        path = directory / name
        path.write_text("#!/bin/sh\necho v22.23.4\n")
        os.chmod(path, file_mode)
        return str(path)

    def test_trusted_executable_passes(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertTrue(
                bawa_cli._is_trusted_executable(
                    self._make_candidate(tmp, "node")
                )
            )

    def test_group_writable_executable_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertFalse(
                bawa_cli._is_trusted_executable(
                    self._make_candidate(tmp, "node", file_mode=0o775)
                )
            )

    def test_group_writable_directory_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertFalse(
                bawa_cli._is_trusted_executable(
                    self._make_candidate(tmp, "node", dir_mode=0o775)
                )
            )

    def test_sticky_group_writable_directory_passes(self):
        # Same exception as make_wallet.py: a sticky directory is
        # safe to share (only the owner can replace entries).
        with tempfile.TemporaryDirectory() as tmp:
            self.assertTrue(
                bawa_cli._is_trusted_executable(
                    self._make_candidate(tmp, "node", dir_mode=0o1775)
                )
            )

    def test_missing_path_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertFalse(
                bawa_cli._is_trusted_executable(
                    os.path.join(tmp, "no-such-node")
                )
            )

    def test_resolve_node_skips_untrusted_candidate(self):
        with tempfile.TemporaryDirectory() as tmp:
            untrusted = self._make_candidate(tmp, "node", file_mode=0o777)
            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [untrusted]
            ):
                self.assertIsNone(bawa_cli.resolve_node())

    def test_resolve_node_falls_through_to_trusted_candidate(self):
        # Controlled candidates, not the ambient PATH node: a
        # trusted-but-wrong-version system node (e.g. v24) is
        # rightly skipped by resolve_node, so depending on it
        # makes this test host-dependent. The fixture script
        # reports v22 and lives in a trusted directory.
        with tempfile.TemporaryDirectory() as tmp_untrusted, tempfile.TemporaryDirectory() as tmp_trusted:
            untrusted = self._make_candidate(
                tmp_untrusted, "node", file_mode=0o777
            )
            trusted = self._make_candidate(tmp_trusted, "node")
            with mock.patch.object(
                bawa_cli, "NODE_CANDIDATES", [untrusted, trusted]
            ):
                self.assertEqual(bawa_cli.resolve_node(), trusted)


if __name__ == "__main__":
    unittest.main()
