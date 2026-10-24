"""Compatibility launcher; the installed Anyplay package owns the shared client."""

from media_cli.services.android_webview.client import ProbeClient, ProbeError, main

__all__ = ['ProbeClient', 'ProbeError', 'main']

if __name__ == '__main__':
    raise SystemExit(main())
