import time
import unittest

from media_cli.services.android_webview import client as probe


class FakeClient(probe.ProbeClient):
    def __init__(self):
        self.calls = []
        self.head = 1
        self.fail_poll = False
        self.supported = True

    def _request(self, method, path, body=None, **kwargs):
        self.calls.append((method, path, body, kwargs))
        if path == '/v1/health':
            return {'mediated_fetch': self.supported}
        if path == '/v1/jobs':
            return {'job': {'id': 'j'}}
        if path.endswith('/reply'):
            self.head += 1
            return {}
        if path.endswith('/cancel'):
            return {}
        if path == '/v1/jobs/j':
            if self.fail_poll:
                raise probe.ProbeError('test polling failure')
            if self.head > 2:
                return {'job': {'status': 'ok', 'result': 42}}
            return {'job': {'status': 'running', 'request': {
                'id': self.head, 'url': 'https://s.vidcloud.se/test',
                'method': 'GET', 'headers': {}, 'body': None}}}
        raise AssertionError(path)


class MediatedTest(unittest.TestCase):
    def response(self, request):
        return {'id': request['id'], 'status': 200, 'headers': {}, 'body': 'eA=='}

    def test_two_exchanges_share_one_job_and_deadline(self):
        c = FakeClient()
        deadline = time.monotonic() + 3
        seen = []
        result = c.run_mediated('s', '1', lambda r: seen.append(r['id']) or self.response(r), deadline)
        self.assertEqual(result['result'], 42)
        self.assertEqual(seen, [1, 2])
        submit = [x for x in c.calls if x[1] == '/v1/jobs']
        self.assertEqual(len(submit), 1)
        self.assertTrue(submit[0][2]['mediated'])
        self.assertLessEqual(submit[0][2]['timeout_ms'], 3000)
        self.assertTrue(all(x[3].get('deadline') == deadline for x in c.calls if not x[1].endswith('/cancel')))

    def test_callback_error_cancels_and_does_not_replay(self):
        c = FakeClient()
        def fail(_):
            raise ValueError('signed URL must never escape')
        with self.assertRaisesRegex(probe.ProbeError, '^Mediated request failed$'):
            c.run_mediated('s', '1', fail, time.monotonic() + 3)
        self.assertEqual(len([x for x in c.calls if x[1] == '/v1/jobs']), 1)
        self.assertTrue(any(x[1].endswith('/cancel') for x in c.calls))

    def test_poll_failure_cancels(self):
        c = FakeClient(); c.fail_poll = True
        with self.assertRaises(probe.ProbeError):
            c.run_mediated('s', '1', self.response, time.monotonic() + 3)
        self.assertTrue(any(x[1].endswith('/cancel') for x in c.calls))

    def test_old_companion_is_not_dispatched(self):
        c = FakeClient(); c.supported = False
        with self.assertRaisesRegex(probe.ProbeError, 'update'):
            c.run_mediated('s', '1', self.response, time.monotonic() + 3)
        self.assertFalse(any(x[1] == '/v1/jobs' for x in c.calls))

    def test_wrong_response_id_and_expiry_cancel(self):
        c = FakeClient()
        with self.assertRaises(probe.ProbeError):
            c.run_mediated('s', '1', lambda r: {**self.response(r), 'id': 8}, time.monotonic() + 3)
        self.assertTrue(any(x[1].endswith('/cancel') for x in c.calls))
        c = FakeClient()
        with self.assertRaises(probe.ProbeError):
            c.run_mediated('s', '1', self.response, time.monotonic() - 1)
        self.assertEqual(c.calls, [])


if __name__ == '__main__':
    unittest.main()
