#!/usr/bin/env python3
"""Run the release checks sequentially against the running local demonstration setup."""
import argparse
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
API_CHECKS = [
    'foundation', 'demo-scenario', 'authentication', 'faculty-management', 'internships',
    'cv', 'applications', 'tracking', 'recommendations', 'fresh-database',
]
BROWSER_CHECKS = [
    'authentication', 'faculty', 'internships', 'cv', 'applications', 'tracking',
]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--browser', action='store_true', help='Also run Chromium workflows; requires Node and Playwright')
    args = parser.parse_args()
    checks = [(name, [sys.executable, f'scripts/verify-{name}.py']) for name in API_CHECKS]
    if args.browser:
        checks += [(name + ' browser', ['node', f'scripts/verify-{name}-browser.mjs']) for name in BROWSER_CHECKS]
    for name, command in checks:
        print(f'Running {name}...', flush=True)
        subprocess.run(command, cwd=ROOT, check=True)
    print(f'PASS: {len(checks)} release checks. Recommendation browser fixtures run separately; see README.md.', flush=True)


if __name__ == '__main__':
    main()
