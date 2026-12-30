"""Check the offline build inputs, optionally copying only pinned files from existing local sources."""
import argparse
import gzip
import hashlib
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parents[1]
KIT = Path('hex/android/local-tinyasr')
LID = {'assets/lid.ort', 'assets/licenses/lid-notices.txt', 'jniLibs/arm64-v8a/libhexlid.so'}
# The 70 non-kit files are from anomalyco/hex a73c78f559e788c0e940a0acf1eeae098e802ae6.
LOCK = Path(__file__).with_name('inputs.sha256')
# TelegramMessenger/TinyASR 7a22af6ecb5b28aab96afb92be6b528b079a4d7d LFS objects.
MODELS = {
    'assets/hi-mr-ur.tzf': ('hi-mr-ur.tzf.gz', 'e3e961db0dfb0fc7508b70015280a1e7aae97d5a458840ca08b7d475e59a94ed'),
    'assets/en.tzf': ('en-es-it-pt.tzf.gz', '7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20'),
    'assets/silero_vad.onnx': ('silero_vad.onnx.gz', '4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13'),
}


def read_input(path):
    return gzip.open(path, 'rb') if path.suffix == '.gz' else path.open('rb')


def digest(path, unpack=False):
    h = hashlib.sha256()
    with (read_input(path) if unpack else path.open('rb')) as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def plan(args):
    pins = {}
    for line in LOCK.read_text(encoding='ascii').splitlines():
        sha, name = line.split('  ', 1)
        path = Path(name)
        if (not name.startswith('hex/') or '..' in path.parts or path in pins
                or path.as_posix() != name or len(sha) != 64):
            raise ValueError('Invalid input lock entry')
        pins[path] = sha
    if len(pins) != 78:
        raise ValueError('Incomplete input lock')
    kit = args.kit or ROOT / KIT
    if bool(args.runtime) != bool(args.models) or (args.kit and args.runtime):
        raise ValueError('Use either --kit or the pair --runtime and --models')
    if args.typing_only and (args.hindi_gzip or args.kit or args.runtime or (ROOT / KIT).exists()):
        raise ValueError('--typing-only requires an absent local-tinyasr directory')
    lid = not args.typing_only and any((base / f).exists() for base in (kit, ROOT / KIT) for f in LID)
    pending, errors = [], []
    count = 0
    for path, sha in pins.items():
        dst = ROOT / path
        compressed = None
        if KIT in path.parents:
            rel = path.relative_to(KIT)
            if args.typing_only or (not lid and rel.as_posix() in LID):
                continue
            src = kit / rel
            if args.hindi_gzip and rel.as_posix() == 'assets/hi-mr-ur.tzf':
                filename, compressed = MODELS[rel.as_posix()]
                src = args.hindi_gzip
                if src.name != filename or not src.is_file() or digest(src) != compressed:
                    raise ValueError('Missing or incorrect pinned Hindi archive')
            elif args.runtime and rel.as_posix() in MODELS:
                filename, compressed = MODELS[rel.as_posix()]
                src = args.models / filename
            elif args.runtime and rel.as_posix() == 'lib/arm64-v8a/libtinyasr.a':
                src = args.runtime / 'target/aarch64-linux-android/release/libtinyasr.a'
            elif args.runtime and rel.as_posix() == 'include/tinyasr.h':
                src = args.runtime / rel
        else:
            src = args.hex / path.relative_to('hex') if args.hex else dst
        count += 1
        if dst.is_symlink() or not dst.resolve().is_relative_to(ROOT):
            errors.append(f'Unsafe destination: {path}')
        elif dst.exists():
            if not dst.is_file() or digest(dst) != sha:
                errors.append(f'Existing file differs, refusing to overwrite: {path}')
        elif not src.is_file():
            errors.append(f'Missing: {path}')
        elif compressed and digest(src) != compressed:
            errors.append(f'Incorrect compressed source checksum: {src.name}')
        elif digest(src, unpack=True) != sha:
            errors.append(f'Incorrect source checksum: {path}')
        else:
            pending.append((src, dst, sha))
    # Android packages all files below the additional kit asset and library roots.
    for folder in ['assets', 'jniLibs']:
        for f in (ROOT / KIT / folder).rglob('*'):
            if f.is_symlink() or (f.is_file() and f.relative_to(ROOT) not in pins):
                errors.append(f'Unexpected kit entry: {f.relative_to(ROOT)}')
    if errors:
        raise ValueError('\n'.join(errors) + f'\n{len(errors)} input problems. No files copied.')
    return pending, count, lid


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('--hex', type=Path, help='local pinned Hex checkout, containing android/ and resources/')
    parser.add_argument('--runtime', type=Path, help='local dkaraush/tinyasr checkout with compiled ARM64 archive')
    parser.add_argument('--models', type=Path, help='local directory containing all three pinned Telegram gzip files')
    parser.add_argument('--hindi-gzip', type=Path, help='verified local hi-mr-ur.tzf.gz to supplement a baseline kit')
    parser.add_argument('--kit', type=Path, help='local speech kit, containing include/, lib/ and assets/')
    parser.add_argument('--typing-only', action='store_true', help='explicitly omit speech support')
    parser.add_argument('--prepare', action='store_true', help='copy verified missing files, never download or overwrite')
    args = parser.parse_args()
    pending, count, lid = plan(args)
    if args.prepare:
        for src, dst, sha in pending:
            dst.parent.mkdir(parents=True, exist_ok=True)
            with read_input(src) as source, dst.open('xb') as output:
                shutil.copyfileobj(source, output)
            if digest(dst) != sha:
                raise ValueError(f'Copy failed checksum: {dst.relative_to(ROOT)}')
    mode = 'typing only' if args.typing_only else 'TinyASR + experimental detector' if lid else 'TinyASR'
    print(f'{count} verified inputs ({mode}).')
    if pending and not args.prepare:
        print(f'Dry run only. {len(pending)} files still need copying with --prepare.')
    elif pending:
        print(f'Prepared {len(pending)} verified inputs.')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError) as error:
        sys.exit(str(error))
