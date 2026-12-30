#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the provisioned SDK}"
export GIT_ALLOW_PROTOCOL=file
c="$ANDROID_HOME/cmake/3.22.1/bin"
bin="$ANDROID_HOME/ndk/27.2.12479018/toolchains/llvm/prebuilt/darwin-x86_64/bin"
python3 prepare.py
"$c/cmake" -S deps/protobuf -B host-proto -G Ninja -DCMAKE_MAKE_PROGRAM="$c/ninja" -DFETCHCONTENT_FULLY_DISCONNECTED=ON -Dprotobuf_BUILD_TESTS=OFF -Dprotobuf_WITH_ZLIB=OFF -DCMAKE_BUILD_TYPE=Release -DCMAKE_CXX_FLAGS_RELEASE="-O1 -DNDEBUG"
"$c/ninja" -C host-proto -j"${JOBS:-5}" protoc
test "$(host-proto/protoc --version)" = "libprotoc 3.21.12"
bash configure.sh host hexlid
host/hexlid lang_classifier_95.onnx kit/assets/lid.ort
bash configure.sh android hexlid
mkdir -p kit/jniLibs/arm64-v8a
lib="$PWD/kit/jniLibs/arm64-v8a/libhexlid.so"
"$bin/llvm-strip" --strip-unneeded -o "$lib" android/libhexlid.so
"$c/cmake" -DNM="$bin/llvm-nm" -DLIB="$lib" -P app/hex/android/app/src/main/cpp/check-imports.cmake
shasum -a 256 kit/assets/lid.ort "$lib" kit/assets/licenses/lid-notices.txt
