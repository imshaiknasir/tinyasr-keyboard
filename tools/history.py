"""Package notes for the current build and up to nine previous releases."""
from pathlib import Path
import re
import subprocess
import sys

legacy = {
    '0.2.8': ['Save pending preferences before installation.', 'Open Feedback to report a GitHub issue.', 'Build and sign updates through GitHub Actions.'],
    '0.2.5': ['See available updates beside the microphone.', 'Download the APK from the keyboard.', 'Verify the download before Android asks to install.'],
    '0.2.4': ['Choose a light, dark or system theme.', 'See feedback while recording.', 'Keep swipe suggestions visible after typing.'],
}

def git(*args):
    return subprocess.check_output(['git', *args], text=True).strip()

def history(version):
    seen = {version}
    previous = Path('tools/highlights.txt').read_text().strip().splitlines()
    if not 3 <= len(previous) <= 4 or not all(0 < len(line) <= 150 for line in previous):
        raise ValueError('Write three or four short lines in tools/highlights.txt')
    pages = [(version, "HEAD", previous)]
    for tag in git('tag', '--merged', 'HEAD', '--sort=-version:refname').splitlines():
        match = re.fullmatch(r'v(\d+\.\d+\.\d+)-debug-[a-f0-9]{7,40}', tag)
        if not match or match[1] in seen:
            continue
        number = match[1]
        lines = legacy.get(number) or git('show', tag + ':tools/highlights.txt').splitlines()
        pages.append((number, tag, lines))
        seen.add(number)
        if len(pages) == 11:
            break
    for i, (number, ref, lines) in enumerate(pages[:10]):
        if i + 1 < len(pages) and lines == pages[i + 1][2]:
            # Avoid repeating highlights when a maintainer omitted the notes edit.
            lines = git('log', '-4', '--format=%s', pages[i + 1][1] + '..' + ref).splitlines()
        yield ([number] if i else []) + lines

if __name__ == '__main__':
    pages = list(history(sys.argv[1]))
    dest = Path('hex/android/app/build/history')
    dest.mkdir(parents=True, exist_ok=True)
    (dest / 'history.txt').write_text('\n\n'.join('\n'.join(page) for page in pages))
