#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
test -e "$ndk/build/cmake/android.toolchain.cmake"
pin=c86095415d1b5d7983f8892799e0992a9dbce5e9
if [ ! -d out/engine/.git ]; then git init -q out/engine; fi
git -C out/engine fetch --depth=1 https://github.com/ServeurpersoCom/omnivoice.cpp.git "$pin"
git -C out/engine checkout --detach --force "$pin"
git -C out/engine submodule update --init --depth 1
test "$(git -C out/engine/ggml rev-parse HEAD)" = 9b044a1dabb929ba14444fab3fdff5ddebe067ee
mkdir -p out/assets
cp out/engine/LICENSE out/assets/OmniVoice.txt
cp out/engine/ggml/LICENSE out/assets/GGML.txt
target=omnivoice-core
if test -f bridge.cpp; then
  cp bridge.cpp out/engine/
  cat >> out/engine/CMakeLists.txt <<'CMAKE'

add_library(tege SHARED bridge.cpp)
target_link_libraries(tege PRIVATE omnivoice-core log)
link_ggml_backends(tege)
CMAKE
  target=tege
fi
cmake -S out/engine -B out/arm64 -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static \
  -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
  -DBUILD_SHARED_LIBS=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_CPU_KLEIDIAI=OFF \
  -DGGML_LLAMAFILE=OFF -DGGML_BLAS=OFF -DGGML_METAL=OFF -DGGML_BACKEND_DL=OFF
cmake --build out/arm64 --target "$target" -j 3
