#!/usr/bin/env python3
"""Permit signing 0.43 only from the validated sources and exact version bump."""
import json, os, re, subprocess
from pathlib import Path

def git(*args):
    return subprocess.check_output(['git', *args], text=True).strip()

approved=json.loads(Path('.github/release/pandora-0.43-approved.json').read_text())
tested=approved['tested_sha']
parent=approved['validated_parent']
for sha in (tested, parent):
    if not re.fullmatch(r'[0-9a-f]{40}', sha):
        raise SystemExit('Invalid approved SHA')
if git('rev-parse','HEAD^') != parent:
    raise SystemExit('Release parent differs from approved parent')
if git('rev-parse',parent+'^') != tested:
    raise SystemExit('Validated source not found in the parent')
if set(git('diff','--name-only',tested,parent).splitlines()) != {'docs/ATUALIZACAO_0.43_GALERIA_DESEMPENHO.md'}:
    raise SystemExit('Unexpected modifications after Android runtime validation')
allowed={
    'app/build.gradle.kts', '.github/workflows/android-release.yml',
    '.github/workflows/android-upgrade.yml', '.github/scripts/test-upgrade.sh',
    '.github/scripts/verify-release-043.py', '.github/release/pandora-0.43-approved.json',
}
if set(git('diff','--name-only',parent,'HEAD').splitlines()) != allowed:
    raise SystemExit('Unexpected release changes')
before=subprocess.check_output(['git','show',tested+':app/build.gradle.kts'],text=True)
expected=before.replace('versionCode = 88','versionCode = 89').replace('versionName = "0.42"','versionName = "0.43"')
if Path('app/build.gradle.kts').read_text() != expected:
    raise SystemExit('Only the validated version bump is permitted')
for key,name in [('checks_run','Pandora Reconstruction Checks'),('runtime_run','Pandora Library, Music and Archive Runtime')]:
    ident=approved[key]
    if type(ident) is not int or ident<=0:
        raise SystemExit('Invalid test run ID')
    row=json.loads(subprocess.check_output(['gh','api',f'repos/{os.environ["GITHUB_REPOSITORY"]}/actions/runs/{ident}'],text=True))
    if not (row['name']==name and row['head_sha']==tested and row['head_branch']=='correcoes/pandora-0.43' and row['status']=='completed' and row['conclusion']=='success'):
        raise SystemExit('Approved test run did not pass: '+name)
    print('Approved:',name,ident,tested)
