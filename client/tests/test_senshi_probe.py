import importlib.util
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
spec = importlib.util.spec_from_file_location('senshi_probe', Path(__file__).resolve().parents[1] / 'senshi_webview_probe.py')
senshi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(senshi)


class SenshiProbeTest(unittest.TestCase):
    def test_sub_only_title_does_not_require_nonexistent_dub(self):
        class Provider:
            base_url = 'https://senshi.to'
            def _fetch_json(self, url):
                return [{'status': 'hardsub', 'remote_source_id': '123'}]
            def episode_sources(self, title, episode, language):
                if language != 'sub':
                    raise AssertionError('Dub does not exist in this catalog')
                return {'episode': {'sourceUrls': [{'type': 'hls', 'resolution': '1080p'}]}}
        passed, rows = senshi.probe_languages(Provider(), '47917', '1')
        self.assertTrue(passed)
        self.assertEqual(rows[1], {'language': 'dub', 'available': False, 'sources': 0, 'qualities': []})

    def test_empty_catalog_is_not_a_successful_unavailable_title(self):
        class Provider:
            base_url = 'https://senshi.to'
            def _fetch_json(self, url):
                return []
        with self.assertRaises(senshi.ProbeError):
            senshi.probe_languages(Provider(), '47917', '1')

    def test_runtime_stays_encoded_and_browser_envelope_is_bounded(self):
        source = "window.__oct = {open: async id => ({id})}; // marker\n"
        program = senshi.browser_program(source, 42, 'test user agent')
        self.assertNotIn(source, program)
        self.assertIn('window.__oct.open(42)', program)
        self.assertIn('test user agent', program)
        self.assertIn('https://senshi.to', program)
        self.assertLess(len(senshi.browser_program('x' * 524288, 42, 'test').encode()), 786432)

    def test_invalid_source_ids_and_sizes_fail_before_dispatch(self):
        for value in (True, 0, -1, '../test', '1;fetch(1)', '1' * 13):
            with self.assertRaises(senshi.ProbeError):
                senshi.browser_program('x', value, 'test')
        with self.assertRaises(senshi.ProbeError):
            senshi.browser_program('x' * 524289, 42, 'test')


if __name__ == '__main__':
    unittest.main()
