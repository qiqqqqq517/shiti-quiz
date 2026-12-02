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

def commit_for(ref):
    if not ref or not ref.strip():
        raise ValueError('Git baseline is empty.')
    sha=subprocess.check_output(
        ['git','rev-parse','--verify',ref+'^{commit}'], cwd=ROOT, text=True
    ).strip()
    if not re.fullmatch('[0-9a-f]{40,64}',sha):
        raise ValueError('Invalid Git commit.')
    return sha


def file_at(commit, path):
    return subprocess.check_output(
        ['git','show',commit+':'+path], cwd=ROOT
    ).decode('utf-8')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--released-ref',required=True)
    parser.add_argument('--changed-since',metavar='BASE')
    args=parser.parse_args()
    try:
        released_sha=commit_for(args.released_ref)
        released=versions(file_at(released_sha,ANDROID),file_at(released_sha,DESKTOP))
        candidate=versions((ROOT/ANDROID).read_text(encoding='utf-8'),(ROOT/DESKTOP).read_text(encoding='utf-8'))

        if args.changed_since is None:
            issues=problems(candidate,released)
            print(json.dumps({'releasedRef':args.released_ref,'releasedCommit':released_sha,
                              'released':released,'candidate':candidate,
                              'passed':not issues,'issues':issues},
                             ensure_ascii=False,indent=2))
            return 1 if issues else 0

        changed_sha=commit_for(args.changed_since)
        changed=versions(file_at(changed_sha,ANDROID),file_at(changed_sha,DESKTOP))
        applicable=candidate != changed
        issues=problems(candidate,released) if applicable else []
        print(json.dumps({'releasedRef':args.released_ref,'releasedCommit':released_sha,
                          'changedSince':args.changed_since,'changedSinceCommit':changed_sha,
                          'changedSinceVersions':changed,'released':released,
                          'candidate':candidate,'applicable':applicable,
                          'passed':not issues,'issues':issues},
                         ensure_ascii=False,indent=2))
        return 1 if issues else 0
    except (OSError,UnicodeError,ValueError,subprocess.CalledProcessError) as error:
        print(json.dumps({'passed':False,'refused':type(error).__name__,
                          'message':'Release metadata or baseline could not be verified.'}))
        return 2

if __name__=='__main__':
    raise SystemExit(main())
