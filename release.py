#!/usr/bin/env python3
"""Writes dist/updates.json for dist/NirTV.apk: release.py <news line> [<news line> ...]

Both files go to the top folder of the main branch, with these names: NirTV.apk first, and updates.json at least
ten minutes later, because GitHub keeps the old files for some minutes. From then on every device offers the update.
Version 1.0-beta2 (code 2) and older read the same two files from the newest full GitHub release instead.
"""
import hashlib, json, pathlib, re, subprocess, sys

if len(sys.argv) < 2:
    sys.exit(__doc__)
dist = pathlib.Path(__file__).resolve().parent / 'dist'
apk = dist / 'NirTV.apk'
badging = subprocess.run(['aapt', 'dump', 'badging', str(apk)], capture_output=True, text=True).stdout
package, code, version = re.search(r"name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging).groups()
data = apk.read_bytes()
(dist / 'updates.json').write_text(json.dumps({'apps': [{
    'package': package, 'name': 'NirTV', 'versionCode': int(code), 'versionName': version, 'file': apk.name,
    'size': len(data), 'sha256': hashlib.sha256(data).hexdigest(), 'news': sys.argv[1:]}]},
    ensure_ascii=False, indent=1) + '\n', 'utf-8')
print(package, version, code)
