#!/usr/bin/env python3
"""Compile and stress the actual native Android input queue used by the launcher."""
from pathlib import Path
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
QUEUE_DIR = ROOT / "app_pojavlauncher/src/main/jni/input_queue"
CMAKE = ROOT / "app_pojavlauncher/src/main/jni/CMakeLists.txt"

cmake = CMAKE.read_text()
required_wiring = (
    'set(AERIX_INPUT_QUEUE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/input_queue")',
    '"${AERIX_GLFW_SOURCE_DIR}/android_input_queue.c"',
    "PROPERTY HEADER_FILE_ONLY TRUE",
    'COMPILE_OPTIONS "-include" "${AERIX_INPUT_QUEUE_DIR}/android_input_queue.h"',
    'target_sources(glfw PRIVATE "${AERIX_INPUT_QUEUE_DIR}/android_input_queue.c")',
)
for fragment in required_wiring:
    if fragment not in cmake:
        raise SystemExit(f"Native queue CMake wiring is missing: {fragment}")

with tempfile.TemporaryDirectory(prefix="aerix-input-queue-") as temporary:
    binary = Path(temporary) / "android_input_queue_stress"
    compiler = os.environ.get("CC", "cc")
    command = [
        compiler,
        "-std=c11",
        "-O1",
        "-g",
        "-Wall",
        "-Wextra",
        "-Werror",
        "-pthread",
        "-fsanitize=address,undefined",
        "-fno-omit-frame-pointer",
        f"-I{ROOT / 'tests/android_input_queue_stubs'}",
        f"-I{QUEUE_DIR}",
        str(ROOT / "tests/android_input_queue_stress.c"),
        str(QUEUE_DIR / "android_input_queue.c"),
        "-o",
        str(binary),
    ]
    subprocess.run(command, check=True)
    if b"aerix-mutex-input-queue-v1\0" not in binary.read_bytes():
        raise SystemExit("The compiled queue backend marker is missing")
    environment = os.environ.copy()
    environment["ASAN_OPTIONS"] = "detect_leaks=1:halt_on_error=1"
    environment["UBSAN_OPTIONS"] = "halt_on_error=1:print_stacktrace=1"
    subprocess.run([str(binary)], check=True, timeout=45, env=environment)

print("Native input queue CMake wiring check passed")
