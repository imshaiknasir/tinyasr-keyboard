"""Offline preparation. Run in a fresh unpacked source supplement directory."""
from pathlib import Path as P
import hashlib, re, shutil, subprocess, zipfile
def check(file, sha):
    if hashlib.sha256(P(file).read_bytes()).hexdigest() != sha:
        raise SystemExit('Input mismatch ' + str(file))
def revision(repo, sha):
    head = subprocess.check_output(['git','-C',repo,'rev-parse','HEAD'],text=True).strip()
    if head != sha or subprocess.check_output(['git','-C',repo,'status','--porcelain','--ignored']):
        raise SystemExit('Need clean pinned checkout ' + repo)
# No published 0.2.6 app Git revision is asserted here. Pin detector sources by hash.
for rel, sha in {
    'app/native/lid/classifier.cc':'164e3700d7b1db9bb94be19ab84a62df987c842fa1a112e6680822355ff2c17b',
    'app/native/lid/ort-deny-loader.inc':'7504e210e84e22249a979bb587c5c63d110b003a9276de207019bb3627fa513a',
    'app/native/lid/target.cmake':'065f16da3ef68cc2bbef82aad0c691cf641d83ba31fa5623e0e0e2d2c4a2f03f',
    'app/hex/android/app/src/main/cpp/check-imports.cmake':'afa79ee87aab525cf40363b1a7b99dbfb520e157e2a6626cb61e3fe3bca8c020',
}.items():
    check(rel, sha)
revision('ort-source','f217402897f40ebba457e2421bc0a4702771968e')
revision('eigen-verified','1d8b82b0740839c0de7f1242a3585e3390ff5f33')
check('lang_classifier_95.onnx','12a91f706ad6ca5a5eba4e84a96739d077e56f121ec71db86a752f62e218a227')
check('ort-source/cmake/deps.txt','468529b3ae2d75569da5002aa21d79f3e0a673ba12e5742ec77cd12fb7309510')
P('deps').mkdir()
for line in P('dependencies.txt').read_text().splitlines():
    name, sha, url = line.split()
    archive = P('archives') / url.split('/')[-1]
    check(archive,sha)
    dest = P('deps')/('unpack-'+name)
    with zipfile.ZipFile(archive) as z:
        z.extractall(dest)
    child, = dest.iterdir()
    child.rename(P('deps')/name)
    dest.rmdir()
shutil.copytree('deps','dep-work')
shutil.copytree('ort-source','work',ignore=shutil.ignore_patterns('.git'),symlinks=True)
for name in ('protobuf','flatbuffers','onnx'):
    paths = sorted((P('ort-source/cmake/patches')/name).glob('*.patch'))
    if not paths: raise SystemExit('Missing upstream patches')
    subprocess.run(['git','apply','--whitespace=nowarn',*[str(p.resolve()) for p in paths]],
                   cwd=P('dep-work')/name,check=True)
for file in ['base/internal/low_level_alloc.cc','debugging/failure_signal_handler.cc']:
    p=P('dep-work/abseil_cpp/absl')/file
    s,n=re.subn(r'#if defined\(PR_SET_VMA\) && defined\(PR_SET_VMA_ANON_NAME\).*?#endif','',p.read_text(),flags=re.S)
    if n!=1 or 'prctl(' in s: raise SystemExit('Unexpected Abseil source')
    p.write_text(s)
check('dep-work/abseil_cpp/absl/base/internal/low_level_alloc.cc','4a8784d9e1dae47b73528e33001c9185fae9d2cfeeb86e820cc054bb29be7b4c')
check('dep-work/abseil_cpp/absl/debugging/failure_signal_handler.cc','6b6e45b088a710228477a0f430dae195fcbb95648366fa9c3a7260ca070d3ed0')
p=P('work/onnxruntime/core/platform/posix/env.cc')
check(p,'5d30cedf5e06ccb14e5a6b5199ae40d76d32b97bb77d4ed73499940947cafff0')
s=p.read_text().replace('#include <dlfcn.h>\n','')
inc=P('app/native/lid/ort-deny-loader.inc').read_text()
# The publication added a license header. Retain the original notice in the source checkout.
body=inc[inc.index('  // The offline Android'):].rstrip()+'\n\n'
p.write_text(s[:s.index('  common::Status LoadDynamicLibrary(')]+body+s[s.index('  std::string FormatLibraryFileName('):])
check(p,'fb9cc73e0914283ae4970b404e737a15f11e22ada24afc5b7ed2d0859865e22d')
with P('work/cmake/CMakeLists.txt').open('a') as out:
    print('\nif(ANDROID)\n  include("'+str(P('app/native/lid/target.cmake').resolve())+'")\nelse()\n  include("'+str(P('convert.cmake').resolve())+'")\nendif()',file=out)
dest=P('kit/assets/licenses')
dest.mkdir(parents=True)
with (dest/'lid-notices.txt').open('w') as out:
    print('Silero LC95 (see silero-mit.txt), converted by ORT 1.22.0. CPU runtime modified to deny loading dynamic libraries. Abseil anonymous mapping names disabled.',file=out)
    for path in [P('ort-source/LICENSE'),P('ort-source/ThirdPartyNotices.txt'),P('eigen-verified/COPYING.MPL2'),P('eigen-verified/COPYING.BSD'),P('eigen-verified/COPYING.MINPACK'),*sorted(p for p in P('deps').glob('*/LICENSE*') if p.is_file())]:
        print(path,path.read_text(),sep='\n',file=out)
check(dest/'lid-notices.txt','e48e29a745a12f44bf59f7aea7bef91f51a353de9446bd579ea0368b98ad1633')
