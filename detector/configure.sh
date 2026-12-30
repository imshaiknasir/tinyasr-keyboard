#!/bin/bash
set -eu
cd "$(dirname "$0")"
export GIT_ALLOW_PROTOCOL=file
d=$PWD
c="$d/kitware/CMake.app/Contents/bin/cmake"
n="$ANDROID_HOME/cmake/3.22.1/bin/ninja"
ndk="$ANDROID_HOME/ndk/27.2.12479018"
args=()
for pair in ABSEIL_CPP:abseil_cpp DATE:date FLATBUFFERS:flatbuffers NLOHMANN_JSON:json GSL:microsoft_gsl MP11:mp11 ONNX:onnx PROTOBUF:protobuf RE2:re2 SAFEINT:safeint; do
 args+=("-DFETCHCONTENT_SOURCE_DIR_${pair%:*}=$d/dep-work/${pair#*:}")
done
case $1 in
android) args+=(-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake -DANDROID_PLATFORM=android-31 -DANDROID_ABI=arm64-v8a -DANDROID_STL=c++_static -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -Donnxruntime_MINIMAL_BUILD=ON -Donnxruntime_EXTENDED_MINIMAL_BUILD=OFF -Donnxruntime_MINIMAL_BUILD_CUSTOM_OPS=OFF "-DCMAKE_CXX_FLAGS_RELEASE=-Os -DNDEBUG -ffunction-sections -fdata-sections -fvisibility=hidden");;
host) args+=("-DCMAKE_CXX_FLAGS_RELEASE=-O0 -DNDEBUG");;
*) exit 2;;
esac
"$c" -S work/cmake -B "$1" -G Ninja -DCMAKE_MAKE_PROGRAM=$n -DCMAKE_BUILD_TYPE=Release "-DCMAKE_C_FLAGS_RELEASE=-O1 -DNDEBUG" -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DFETCHCONTENT_FULLY_DISCONNECTED=ON -DFETCHCONTENT_UPDATES_DISCONNECTED=ON -DFETCHCONTENT_TRY_FIND_PACKAGE_MODE=NEVER -DONNX_CUSTOM_PROTOC_EXECUTABLE="$d/host-proto/protoc" -Donnxruntime_BUILD_UNIT_TESTS=OFF -Donnxruntime_BUILD_SHARED_LIB=OFF -Donnxruntime_ENABLE_CPUINFO=OFF -Donnxruntime_USE_NNAPI_BUILTIN=OFF -Donnxruntime_USE_XNNPACK=OFF -Donnxruntime_USE_KLEIDIAI=OFF -Donnxruntime_DISABLE_CONTRIB_OPS=ON -Donnxruntime_DISABLE_ML_OPS=ON -Donnxruntime_DISABLE_EXTERNAL_INITIALIZERS=ON -Donnxruntime_ENABLE_PYTHON=OFF -Donnxruntime_ENABLE_TRAINING=OFF -Donnxruntime_BUILD_BENCHMARKS=OFF -Donnxruntime_USE_FULL_PROTOBUF=OFF -Dprotobuf_WITH_ZLIB=OFF -Donnxruntime_DEV_MODE=OFF --compile-no-warning-as-error -DFETCHCONTENT_SOURCE_DIR_EIGEN3=$d/eigen-verified "${args[@]}" >"$1.cfg" 2>&1 || { tail -28 "$1.cfg"; exit 1; }
shift_target=$1; shift
"$n" -C "$shift_target" -j${JOBS:-5} "$@" >"$shift_target.log" 2>&1 || { grep -E 'error:|FAILED:' "$shift_target.log" | head -10 | cut -c1-350; exit 1; }
