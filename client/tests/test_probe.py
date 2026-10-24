import contextlib
import json
import hashlib
import hmac
import os
from pathlib import Path
import stat
import tempfile
import threading
import time
import signal
import unittest
from unittest import mock
import io
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from media_cli.services.android_webview import client as probe

TOKEN = "a" * 64
SERVER_ID = "d" * 64


def mac(message):
    return hmac.new(TOKEN.encode(), message.encode(), hashlib.sha256).hexdigest()


class Handler(BaseHTTPRequestHandler):
    records = []
    response = {"app": "anyplay-webview", "protocol": 1, "ok": True}
    status = 200
    redirect = None
    impersonate = False
    tamper = False
    bad_proof = False
    drip = False
    drip_headers = False

    def log_message(self, *args):
        pass

    def do_GET(self):
        self.do_POST()

    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        self.records.append((self.path, dict(self.headers), body))
        proof = None
        if self.path == "/v1/prove":
            nonce = json.loads(body)["client_nonce"]
            response = {"app": "anyplay-webview", "protocol": 1, "ok": True,
                        "server_id": SERVER_ID, "proof": "0" * 64 if self.impersonate else mac("server-proof:v1\n" + nonce + "\n" + SERVER_ID)}
            if self.bad_proof:
                response["proof"] = "\u00e9" * 64
            status = 200
        else:
            response = self.response
            status = self.status
            if self.path != "/v1/pair" and self.headers.get("Authorization", "").startswith("Anyplay-HMAC "):
                nonce, signature = self.headers["Authorization"].removeprefix("Anyplay-HMAC ").split(":")
                timestamp = self.headers["X-Anyplay-Time"]
                digest = hashlib.sha256(body).hexdigest()
                expected = mac("request:v1\n" + SERVER_ID + "\n" + nonce + "\n" + timestamp + "\n" + self.command + "\n" + self.path + "\n" + digest)
                if not hmac.compare_digest(signature, expected):
                    status = 401
                encoded = json.dumps(response).encode()
                proof = mac("response:v1\n" + SERVER_ID + "\n" + nonce + "\n" + timestamp + "\n" + str(status) + "\n" + hashlib.sha256(encoded).hexdigest())
                if self.tamper:
                    proof = "0" * 64
        if self.drip_headers:
            try:
                for value in b'HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n':
                    self.wfile.write(bytes([value])); self.wfile.flush(); time.sleep(.02)
            except OSError:
                pass
            return
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        if self.redirect:
            self.send_header("Location", self.redirect)
        if proof:
            self.send_header("X-Anyplay-Response", proof)
        self.end_headers()
        encoded = json.dumps(response).encode()
        if self.drip and self.path == '/v1/prove':
            try:
                for value in encoded:
                    self.wfile.write(bytes([value]))
                    self.wfile.flush()
                    time.sleep(.02)
            except OSError:
                pass
        else:
            self.wfile.write(encoded)


class ProbeTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.token_path = Path(self.temp.name) / "private" / "token"
        Handler.records = []
        Handler.status = 200
        Handler.response = {"app": "anyplay-webview", "protocol": 1, "ok": True}
        Handler.redirect = None
        Handler.impersonate = False
        Handler.tamper = False
        Handler.bad_proof = False
        Handler.drip = False
        Handler.drip_headers = False
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.addCleanup(self.stop_server)
        self.base = "http://127.0.0.1:%s" % self.server.server_port

    def stop_server(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join()

    def client(self):
        return probe.ProbeClient(self.base, self.token_path)

    def pair(self):
        Handler.response = {"app": "anyplay-webview", "protocol": 1, "ok": True, "token": TOKEN}
        self.client().pair("123456789012")
        Handler.response = {"app": "anyplay-webview", "protocol": 1, "ok": True}

    def test_pair_stores_private_token_and_never_echoes_it(self):
        self.pair()
        self.assertEqual(self.token_path.read_text().strip(), TOKEN)
        self.assertEqual(stat.S_IMODE(self.token_path.stat().st_mode), 0o600)
        self.assertEqual(stat.S_IMODE(self.token_path.parent.stat().st_mode), 0o700)
        self.assertEqual(Handler.records[0][0], "/v1/pair")
        self.assertNotIn("Authorization", Handler.records[0][1])
        self.assertEqual(json.loads(Handler.records[0][2]), {"code": "123456789012"})

    def test_health_requires_existing_token(self):
        with self.assertRaises(probe.ProbeError):
            self.client().health()
        self.assertEqual(Handler.records, [])

    def test_authenticated_health_and_no_query_token(self):
        self.pair()
        self.client().health()
        path, headers, _ = Handler.records[-1]
        self.assertEqual(path, "/v1/health")
        self.assertTrue(headers["Authorization"].startswith("Anyplay-HMAC "))
        self.assertNotIn(TOKEN, json.dumps(headers))

    def test_exchange_response_budget_does_not_expand_ordinary_reads(self):
        self.pair()
        Handler.response = {'app': 'anyplay-webview', 'protocol': 1, 'ok': True,
                            'payload': 'x' * 1500000}
        with self.assertRaises(probe.ProbeError):
            self.client().health()
        result = self.client()._request('GET', '/v1/health', response_limit=2097152,
                                       deadline=time.monotonic() + 3)
        self.assertEqual(len(result['payload']), 1500000)

    def test_absolute_deadline_bounds_body_headers_and_credential_lock(self):
        self.pair()
        for headers in (False, True):
            Handler.drip = not headers
            Handler.drip_headers = headers
            started = time.monotonic()
            with self.assertRaises(probe.ProbeError):
                self.client()._request('GET', '/v1/health', deadline=started + .12)
            self.assertLess(time.monotonic() - started, .4)
        Handler.drip = Handler.drip_headers = False
        fd = self.client()._private_dir(exclusive=True)
        try:
            started = time.monotonic()
            with self.assertRaises(probe.ProbeError):
                self.client()._request('GET', '/v1/health', deadline=started + .12)
            self.assertLess(time.monotonic() - started, .4)
        finally:
            os.close(fd)

    def test_short_request_timeout_is_not_expanded_to_extraction_deadline(self):
        self.pair()
        Handler.drip = True
        started = time.monotonic()
        with self.assertRaises(probe.ProbeError):
            self.client()._request('GET', '/v1/health', timeout=.12, deadline=started + 2)
        self.assertLess(time.monotonic() - started, .4)

    def test_wrong_auth_does_not_automatically_repair(self):
        self.pair()
        Handler.status = 401
        with self.assertRaisesRegex(probe.ProbeError, "authentication"):
            self.client().health()
        self.assertEqual([x[0] for x in Handler.records if x[0] != "/v1/prove"], ["/v1/pair", "/v1/health"])
        self.assertEqual(self.token_path.read_text().strip(), TOKEN)

    def test_invalid_identity_and_version_are_rejected_before_token_write(self):
        for response in ({"app": "other", "protocol": 1, "ok": True, "token": TOKEN},
                         {"app": "anyplay-webview", "protocol": 2, "ok": True, "token": TOKEN},
                         {"app": "anyplay-webview", "protocol": 1, "ok": True, "token": "short"}):
            Handler.response = response
            with self.assertRaises(probe.ProbeError):
                self.client().pair("123456789012")
            self.assertFalse(self.token_path.exists())

    def test_does_not_replace_existing_pairing_silently(self):
        self.pair()
        count = len(Handler.records)
        with self.assertRaises(probe.ProbeError):
            self.client().pair("123456789012")
        self.assertEqual(len(Handler.records), count)

    def test_symlink_token_or_parent_rejected(self):
        target = Path(self.temp.name) / "target"
        target.write_text("untouched")
        self.token_path.parent.mkdir()
        self.token_path.symlink_to(target)
        with self.assertRaises(probe.ProbeError):
            self.client().pair("123456789012")
        self.assertEqual(target.read_text(), "untouched")
        self.token_path.unlink()
        self.token_path.parent.rmdir()
        self.token_path.parent.symlink_to(Path(self.temp.name))
        with self.assertRaises(probe.ProbeError):
            self.client().pair("123456789012")

    def test_unsafe_permissions_rejected_on_read(self):
        self.pair()
        self.token_path.chmod(0o644)
        with self.assertRaises(probe.ProbeError):
            self.client().health()

    def test_url_must_be_exact_loopback_http_origin(self):
        for url in ("http://localhost:18765", "http://example.com", "https://127.0.0.1:18765",
                    "http://127.0.0.1:18765/path", "http://user@127.0.0.1:18765",
                    "http://127.0.0.1:18765?token=x", "http://127.0.0.1:18765#fragment"):
            with self.assertRaises(probe.ProbeError):
                probe.ProbeClient(url, self.token_path)

    def test_redirect_is_not_followed(self):
        self.pair()
        Handler.status = 302
        Handler.redirect = self.base + "/stolen"
        with self.assertRaises(probe.ProbeError):
            self.client().health()
        self.assertNotIn("/stolen", [x[0] for x in Handler.records])

    def test_response_limit_and_error_redaction(self):
        self.pair()
        Handler.response = {"app": "anyplay-webview", "protocol": 1, "ok": True,
                            "data": "x" * (1024 * 1024 + 16384)}
        with self.assertRaises(probe.ProbeError) as caught:
            self.client().health()
        self.assertNotIn(TOKEN, str(caught.exception))
        self.assertLess(len(str(caught.exception)), 160)

    def test_submit_and_job_id_validation(self):
        self.pair()
        self.client().submit("session1", "2+2", 30000)
        self.assertEqual(json.loads(Handler.records[-1][2]),
                         {"session_id": "session1", "script": "2+2", "timeout_ms": 30000})
        for identifier in ("../health", "x/y", "bad?token=x", ""):
            with self.assertRaises(probe.ProbeError):
                self.client().poll(identifier)
        with self.assertRaises(probe.ProbeError):
            self.client().submit("session1", "x" * (512 * 1024 + 1), 30000)
        with self.assertRaises(probe.ProbeError):
            self.client().submit("session1", "2+2", 120001)

    def test_impersonator_never_receives_saved_secret_or_authenticated_operation(self):
        self.pair()
        Handler.records = []
        Handler.impersonate = True
        with self.assertRaises(probe.ProbeError):
            self.client().health()
        self.assertEqual([x[0] for x in Handler.records], ["/v1/prove"])
        self.assertNotIn(TOKEN, str(Handler.records))

    def test_tampered_response_is_rejected(self):
        self.pair()
        Handler.tamper = True
        with self.assertRaises(probe.ProbeError):
            self.client().health()

    def test_malformed_server_proof_is_a_bounded_error(self):
        self.pair()
        Handler.bad_proof = True
        with self.assertRaises(probe.ProbeError):
            self.client().health()

    def test_storage_works_without_hardlink_api(self):
        with mock.patch.dict(probe.os.__dict__):
            probe.os.__dict__.pop("link", None)
            self.pair()
            self.assertEqual(self.client()._load_token(), TOKEN)

    def test_store_never_replaces_existing_file(self):
        self.client()._store_token(TOKEN)
        with self.assertRaises(probe.ProbeError):
            self.client()._store_token("b" * 64)
        self.assertEqual(self.client()._load_token(), TOKEN)

    def test_failed_write_removes_only_new_file(self):
        with mock.patch.object(probe.os, "fsync", side_effect=OSError("test failure")):
            with self.assertRaises(probe.ProbeError):
                self.client()._store_token(TOKEN)
        self.assertFalse(self.token_path.exists())
        self.assertEqual(list(self.token_path.parent.iterdir()), [])

    def test_reader_waits_for_writer_lock(self):
        self.client()._store_token(TOKEN)
        directory = self.client()._private_dir(exclusive=True)
        started = threading.Event()
        finished = threading.Event()
        values = []
        def read():
            started.set()
            values.append(self.client()._load_token())
            finished.set()
        reader = threading.Thread(target=read)
        reader.start()
        try:
            self.assertTrue(started.wait(1))
            self.assertFalse(finished.wait(.05))
        finally:
            os.close(directory)
            reader.join(2)
        self.assertEqual(values, [TOKEN])

    def test_store_failure_explains_remote_pairing_state(self):
        Handler.response = {"app": "anyplay-webview", "protocol": 1, "ok": True, "token": TOKEN}
        with mock.patch.object(probe.ProbeClient, "_store_token", side_effect=probe.ProbeError("storage failed")):
            with self.assertRaisesRegex(probe.ProbeError, "Revoke pairing"):
                self.client().pair("123456789012")

    def test_pair_command_opens_app_before_prompt(self):
        order = []
        with mock.patch.object(probe, "open_companion", create=True, side_effect=lambda: order.append("open")), \
             mock.patch.object(probe.getpass, "getpass", side_effect=lambda _: order.append("prompt") or "123456789012"), \
             mock.patch.object(probe.ProbeClient, "pair", return_value={"paired": True}), \
             contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(probe.main(["pair"]), 0)
        self.assertEqual(order, ["open", "prompt"])

    def test_android_launch_has_fixed_target_no_secrets_and_bounded_timeout(self):
        with mock.patch.object(probe.sys, "platform", "android"), \
             mock.patch("subprocess.run", return_value=mock.Mock(returncode=0, stdout="Starting: Intent", stderr="")) as run:
            probe.open_companion()
        self.assertEqual(run.call_args.args[0], ["am", "start", "-n", "dev.anyplay.webview/.LaunchActivity"])
        self.assertLessEqual(run.call_args.kwargs["timeout"], 10)
        self.assertNotIn(TOKEN, str(run.call_args))

    def test_start_reuses_running_service_without_launch(self):
        self.pair()
        with mock.patch('subprocess.run') as run:
            self.assertTrue(self.client().start()['ok'])
        run.assert_not_called()

    def test_start_sends_signed_wake_without_activity_or_secret(self):
        self.pair()
        c = self.client()
        with mock.patch.object(probe.sys, 'platform', 'android'), \
             mock.patch.object(c, 'health', side_effect=[probe.CompanionUnavailable('offline'), {'ok': True}]), \
             mock.patch.object(probe.time, 'time', return_value=100), \
             mock.patch('subprocess.run', return_value=mock.Mock(returncode=0, stdout='', stderr='')) as run:
            self.assertTrue(c.start()['ok'])
        args = run.call_args.args[0]
        self.assertEqual(args[:3], ['am', 'broadcast', '--receiver-foreground'])
        self.assertIn('dev.anyplay.webview/.WakeReceiver', args)
        self.assertIn(mac('wake:v1\n100000'), args)
        self.assertNotIn(TOKEN, str(args))
        self.assertNotIn('LaunchActivity', str(args))

    def test_start_auth_failure_does_not_wake_or_open_ui(self):
        self.pair()
        with mock.patch.object(probe.ProbeClient, 'health', side_effect=probe.ProbeError('authentication failed')), \
             mock.patch('subprocess.run') as run:
            with self.assertRaises(probe.ProbeError): self.client().start()
        run.assert_not_called()

    def test_start_accepts_android_result_ok_despite_am_exit_one(self):
        self.pair()
        c = self.client()
        with mock.patch.object(probe.sys, 'platform', 'android'), \
             mock.patch.object(c, 'health', side_effect=[probe.CompanionUnavailable('offline'), {'ok': True}]), \
             mock.patch('subprocess.run', return_value=mock.Mock(
                 returncode=1, stdout='Broadcast completed: result=-1\n', stderr='')):
            self.assertTrue(c.start()['ok'])

    def test_start_without_pairing_does_not_launch(self):
        with mock.patch('subprocess.run') as run:
            with self.assertRaises(probe.ProbeError): self.client().start()
        run.assert_not_called()

    def test_start_refusal_never_opens_activity(self):
        self.pair()
        with mock.patch.object(probe.sys, 'platform', 'android'), \
             mock.patch.object(probe.ProbeClient, 'health', side_effect=probe.CompanionUnavailable('offline')), \
             mock.patch('subprocess.run', return_value=mock.Mock(returncode=1, stdout='', stderr='Error')) as run:
            with self.assertRaisesRegex(probe.ProbeError, 'manually'): self.client().start()
        self.assertEqual(run.call_count, 1)

    def test_start_readiness_timeout_is_bounded_without_ui(self):
        self.pair()
        with mock.patch.object(probe.sys, 'platform', 'android'), \
             mock.patch.object(probe.ProbeClient, '_load_token', return_value=TOKEN), \
             mock.patch.object(probe.ProbeClient, 'health', side_effect=probe.CompanionUnavailable('offline')), \
             mock.patch.object(probe.time, 'monotonic', side_effect=[0, 9]), \
             mock.patch('subprocess.run', return_value=mock.Mock(returncode=0, stdout='', stderr='')) as run:
            with self.assertRaisesRegex(probe.ProbeError, 'manually'): self.client().start()
        self.assertEqual(run.call_count, 1)

    def test_start_has_absolute_deadline_even_when_health_keeps_waiting(self):
        self.pair()
        c = self.client()
        real_limit = probe.startup_deadline
        started = time.monotonic()
        with mock.patch.object(probe, 'startup_deadline', side_effect=lambda: real_limit(.15)), \
             mock.patch.object(c, 'health', side_effect=lambda **_: time.sleep(2)), \
             mock.patch('subprocess.run') as run:
            with self.assertRaisesRegex(probe.ProbeError, 'manually'): c.start()
        self.assertLess(time.monotonic() - started, .8)
        run.assert_not_called()

    def test_start_preserves_existing_process_alarm(self):
        self.pair()
        signal.setitimer(signal.ITIMER_REAL, 10)
        try:
            with self.assertRaisesRegex(probe.ProbeError, 'manually'): self.client().start()
            self.assertGreater(signal.getitimer(signal.ITIMER_REAL)[0], 8)
        finally:
            signal.setitimer(signal.ITIMER_REAL, 0)

    def test_start_deadline_interrupts_dripping_http_body(self):
        self.pair()
        Handler.drip = True
        real_limit = probe.startup_deadline
        started = time.monotonic()
        with mock.patch.object(probe, 'startup_deadline', side_effect=lambda: real_limit(.15)), \
             mock.patch('subprocess.run') as run:
            with self.assertRaisesRegex(probe.ProbeError, 'manually'): self.client().start()
        self.assertLess(time.monotonic() - started, .8)
        run.assert_not_called()

    def test_profile_session_is_explicit_and_locally_validated(self):
        self.pair()
        c = self.client()
        c.create_session('probe_a')
        self.assertEqual(json.loads(Handler.records[-1][2]), {'profile': 'probe_a'})
        before = len(Handler.records)
        for bad in ('../bad', 'SENSHI', 'PROBE', '', None):
            with self.assertRaises(probe.ProbeError): c.create_session(bad)
        self.assertEqual(len(Handler.records), before)


if __name__ == "__main__":
    unittest.main()
