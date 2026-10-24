"""Standalone Senshi acceptance probe. Does not modify the installed provider."""

import argparse
import base64
import json
import time

from anyplay_webview_probe import ProbeClient, ProbeError
from media_cli.extractors.senshi_webview import browser_program, resolve


def relay_smoke(client):
    sid = client.create_session('senshi')['session_id']
    try:
        seen = []
        def transport(request):
            seen.append(request['id'])
            return {'id': request['id'], 'status': 200, 'headers': {},
                    'body': base64.b64encode(b'21').decode()}
        script = "Promise.all([fetch('https://s.vidcloud.se/anyplay-synthetic'),fetch('https://s.vidcloud.se/anyplay-synthetic')].map(p=>p.then(r=>r.text()))).then(a=>a.reduce((x,y)=>x+Number(y),0))"
        job = client.run_mediated(sid, script, transport, time.monotonic() + 15)
        return job.get('status') == 'ok' and job.get('result') == 42 and seen == [1, 2]
    finally:
        client.close_session(sid)


def probe_languages(provider, title, episode):
    """Compare extraction against one catalog snapshot, not presumed Dub support."""
    endpoint = provider.base_url + '/episode-embeds/' + title + '/' + episode
    original = provider._fetch_json
    embeds = original(endpoint)
    if not isinstance(embeds, list) or not embeds or not all(isinstance(x, dict) for x in embeds):
        raise ProbeError('Senshi episode metadata unavailable')
    provider._fetch_json = lambda url: embeds if url == endpoint else original(url)
    summaries = []
    passed = True
    try:
        for language in ('sub', 'dub'):
            available = any((str(e.get('status') or '').lower() == 'dub') == (language == 'dub') for e in embeds)
            result = provider.episode_sources(title, episode, language) if available else None
            rows = (result or {}).get('episode', {}).get('sourceUrls', [])
            qualities = sorted({str(r.get('resolution')) for r in rows if r.get('type') == 'hls'})
            passed = passed and (not available or bool(qualities))
            summaries.append({'language': language, 'available': available,
                              'sources': len(rows), 'qualities': qualities})
        return passed, summaries
    finally:
        provider._fetch_json = original


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--relay-smoke', action='store_true')
    parser.add_argument('--title', default='52991')
    parser.add_argument('--episode', default='1')
    args = parser.parse_args()
    client = ProbeClient()
    try:
        client.start()
        if args.relay_smoke:
            passed = relay_smoke(client)
            print(json.dumps({'relay_passed': passed}))
            return 0 if passed else 1
        from media_cli.providers.senshi import Senshi
        provider = Senshi()
        cache = {}
        def sources(remote_id):
            key = str(remote_id)
            if key not in cache:
                cache[key] = resolve(remote_id, client=client)
            return cache[key]
        provider._resolve_remote_sources = sources
        passed, summaries = probe_languages(provider, args.title, args.episode)
        for summary in summaries:
            print(json.dumps(summary), flush=True)
        return 0 if passed else 1
    except Exception as error:
        # Never surface source URLs, script bodies or upstream exception text.
        print(json.dumps({'passed': False, 'error_type': type(error).__name__}), flush=True)
        return 1
    finally:
        try:
            client.shutdown()
        except ProbeError:
            pass


if __name__ == '__main__':
    raise SystemExit(main())
