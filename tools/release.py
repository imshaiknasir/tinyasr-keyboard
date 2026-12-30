"""Prepare pinned inputs and package the corresponding source for GitHub releases."""
import hashlib
import re
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

BASE = '3105439de60b543b0888216ed9c187b80a32c0ef'
APK = 'app-debug.apk'
RUNTIME = 'HexPlus-TinyASR-39021c5.zip'
SOURCE = 'HexPlus-detector-source-3105439d.zip'
PINS = {
    APK: '76496646fb5026c8303fa5e053cd159fbcacd26366a4fa6bcf57ba1e57dc9a1e',
    RUNTIME: 'ac019f8cfbdb6c8420c4aeb184500999f6e3eb875cbda250b13e09967f58a6eb',
    SOURCE: '4c04d66a76e76786cc4144f497e72b55f7e32700784aaa0cbe42ad847d79a9b5',
}
REPO = 'https://github.com/imshaiknasir/tinyasr-keyboard'


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1048576), b''):
            h.update(block)
    return h.hexdigest()


def pinned(folder, name):
    path = folder / name
    if digest(path) != PINS[name]:
        raise SystemExit(f'Unexpected baseline asset: {name}')
    return ZipFile(path)


def prepare(folder):
    kit = folder / 'kit'
    with pinned(folder, APK) as apk, pinned(folder, RUNTIME) as runtime:
        for path in ('assets/en.tzf', 'assets/silero_vad.onnx', 'assets/lid.ort',
                     'assets/licenses/lid-notices.txt', 'jniLibs/arm64-v8a/libhexlid.so',
                     'include/tinyasr.h', 'lib/arm64-v8a/libtinyasr.a'):
            archive = runtime if path.startswith(('include/', 'lib/')) else apk
            target = kit / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(archive.read(path.replace('jniLibs/', 'lib/')))
    subprocess.run([sys.executable, 'tools/inputs.py', '--prepare', '--hex', 'upstream', '--kit', kit,
                    '--hindi-gzip', folder / 'hi-mr-ur.tzf.gz'], check=True)


def package(folder, sha, version):
    if not re.fullmatch('[0-9a-f]{40}', sha) or not re.fullmatch(r'0\.2\.[0-9]+', version):
        raise SystemExit('Invalid release coordinates')
    out = Path('dist')
    checksum = digest(out / APK)
    name = 'HexPlus-detector-source-' + sha[:8]
    with pinned(folder, SOURCE) as source, ZipFile(out / (name + '.zip'), 'w') as dest:
        for info in source.infolist():
            data = source.read(info)
            if Path(info.filename).name in ('README.md', 'prepare.py'):
                data = data.replace(BASE.encode(), sha.encode()).replace(BASE[:8].encode(), sha[:8].encode())
                data = data.replace(b'f9b129fda0cd8d3c67d1766cbda51ecc541476f180bd42d32c595e07beb42ace', checksum.encode())
                data = data.replace(b'The build uses the builder', b'For this version set ORG_GRADLE_PROJECT_hexReleaseOffset='
                                    + str(int(version.split('.')[-1]) - 5).encode() + b' in the environment. The build uses the builder')
            info.filename = info.filename.replace(BASE[:8], sha[:8])
            dest.writestr(info, data, compress_type=ZIP_DEFLATED)
    with ZipFile(out / APK) as apk:
        highlights = apk.read('assets/history.txt').decode().split('\n\n')[0]
    bullets = '\n'.join('- ' + line for line in highlights.splitlines())
    (out / 'notes.md').write_text(f"""Hex+ {version} • Android 12+ ARM64 • debug prerelease

{bullets}

Hex Hinglish uses offline dictation. It has a separate package identity from Hex+.

Package `io.github.imshaiknasir.hexplus` • SHA-256 `{checksum}`

[App source and instructions]({REPO}/tree/{sha}) · [Pinned inputs]({REPO}/blob/{sha}/tools/inputs.sha256) · **{name}.zip** contains detector build scripts and notices instructions.

Combined APK distributed under GPL-3.0-or-later. See [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b), [speech models](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models), [Hex](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6), [detector changes]({REPO}/tree/{sha}/native/lid) and the APK’s assets/licenses/ for individual licenses and credits.
""")


if __name__ == '__main__':
    if sys.argv[1] == 'prepare':
        prepare(Path(sys.argv[2]))
    elif sys.argv[1] == 'package':
        package(Path(sys.argv[2]), *sys.argv[3:])
    else:
        raise SystemExit('Expected prepare or package')
