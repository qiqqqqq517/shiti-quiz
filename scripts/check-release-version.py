"""Reject Android/Windows candidates that cannot upgrade the selected release."""
import argparse
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
ANDROID = 'apps/android/app/build.gradle.kts'
DESKTOP = 'apps/android/desktopApp/build.gradle.kts'

def versions(android, desktop):
    code = re.search(r'versionCode\s*=\s*(\d+)', android)
    mobile = re.search(r'else\s*->\s*"(\d+\.\d+\.\d+)"', android)
    pc = re.search(r'val desktopPackageVersion\s*=\s*"(\d+\.\d+\.\d+)"', desktop)
    if not (code and mobile and pc):
        raise ValueError('Cannot parse complete native/desktop version metadata.')
    return {'androidCode':int(code[1]),'androidVersion':mobile[1],'desktopVersion':pc[1]}

def problems(candidate, released):
    issues=[]
    if candidate['androidVersion'] != candidate['desktopVersion']:
        issues.append('Android and Windows versions differ.')
    for key in ('androidVersion','desktopVersion'):
        if tuple(map(int,candidate[key].split('.'))) <= tuple(map(int,released[key].split('.'))):
            issues.append(key + ' must exceed the released version.')
    if candidate['androidCode'] <= released['androidCode']:
        issues.append('Android versionCode must exceed the released code.')
    return issues

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--released-ref',required=True)
    args=parser.parse_args()
    try:
        sha=subprocess.check_output(['git','rev-parse','--verify',args.released_ref+'^{commit}'],cwd=ROOT,text=True).strip()
        if not re.fullmatch('[0-9a-f]{40,64}',sha): raise ValueError('Invalid release commit.')
        def prior(path):
            return subprocess.check_output(['git','show',sha+':'+path],cwd=ROOT).decode('utf-8')
        released=versions(prior(ANDROID),prior(DESKTOP))
        candidate=versions((ROOT/ANDROID).read_text(encoding='utf-8'),(ROOT/DESKTOP).read_text(encoding='utf-8'))
        issues=problems(candidate,released)
        print(json.dumps({'releasedRef':args.released_ref,'releasedCommit':sha,'released':released,'candidate':candidate,'passed':not issues,'issues':issues},ensure_ascii=False,indent=2))
        return 1 if issues else 0
    except (OSError,ValueError,subprocess.CalledProcessError) as error:
        print(json.dumps({'passed':False,'refused':type(error).__name__,'message':'Release metadata or baseline could not be verified.'}))
        return 2

if __name__=='__main__':
    raise SystemExit(main())
