#!/usr/bin/env python3
"""Release guard for 0.42. Only proceed when the reviewed source passed its checks."""
import json, os, re, subprocess, time
from pathlib import Path

def git(*args): return subprocess.check_output(['git',*args],text=True).strip()
approval=json.loads(Path('.github/release/pandora-0.42-approved.json').read_text())
runtime=approval['runtime_sha']; checks=approval['checks_sha']
for sha in [runtime,checks]:
    if not re.fullmatch(r'[a-f0-9]{40}',sha):
        raise SystemExit('Invalid approved commit')
if git('rev-parse','HEAD^') != runtime:
    raise SystemExit('Approval does not identify the parent commit')
# Gate commit may only configure the signing workflow, guard and approved runs.
allowed={'.github/workflows/android-release.yml','.github/scripts/verify-release-042.py','.github/release/pandora-0.42-approved.json'}
if not set(git('diff','--name-only',runtime,'HEAD').splitlines())<=allowed:
    raise SystemExit('Application source changed after approval')
# General checks can be one commit earlier only when changes are fixture/test infrastructure.
changed=git('diff','--name-only',checks,runtime).splitlines()
if any(not(p.startswith('tools/fixtures/') or p in {'tools/generate-pandora-runtime-fixtures.py','.github/workflows/android-image-editor.yml'}) for p in changed):
    raise SystemExit('App or unrelated source changed after general validation')
for key,name,sha in [('runtime_run','Pandora Image Editor Runtime',runtime),('checks_run','Pandora Reconstruction Checks',checks),('debug_run','Android Debug APK',checks)]:
    ident=approval[key]
    if type(ident) is not int or ident<=0: raise SystemExit('Invalid run ID')
    for attempt in range(49):
        row=json.loads(subprocess.check_output(['gh','api',f'repos/{os.environ["GITHUB_REPOSITORY"]}/actions/runs/{ident}'],text=True))
        if not(row['name']==name and row['head_sha']==sha and row['head_branch']=='correcoes/pandora-0.42'):
            raise SystemExit('Unexpected test identity: '+name)
        if row['status']=='completed': break
        if key!='runtime_run' or attempt==48:
            raise SystemExit('Test has not completed: '+name)
        print('Waiting for the approved Android validation:',row['status'],flush=True)
        time.sleep(15)
    if row['conclusion']!='success':
        raise SystemExit('Test failed: '+name)
    print('Approved:',name,ident,sha)
