#!/usr/bin/env bash
# Run the Android bridge on a Linux JVM without an Android UI.
set -euo pipefail
mkdir -p out
javac -d out src/{Sound,Models,Engine}.java tests/Probe.java
java -ea -cp out id.tege.suara.Probe
pin=$(sed -n 's/^pin=//p' native.sh)
git init -q out/hostsrc
git -C out/hostsrc fetch --depth=1 https://github.com/ServeurpersoCom/omnivoice.cpp.git "$pin"
git -C out/hostsrc checkout -f --detach "$pin"
git -C out/hostsrc submodule update --init --depth 1
cp bridge.cpp out/hostsrc/
cat >> out/hostsrc/CMakeLists.txt <<'CMAKE'

add_library(tege SHARED bridge.cpp)
target_include_directories(tege PRIVATE $ENV{JAVA_HOME}/include $ENV{JAVA_HOME}/include/linux)
target_link_libraries(tege PRIVATE omnivoice-core)
link_ggml_backends(tege)
CMAKE
cmake -S out/hostsrc -B out/host -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=OFF -DGGML_OPENMP=OFF
cmake --build out/host --target tege -j 3
java -ea -Djava.library.path=out/host -cp out id.tege.suara.Probe full
