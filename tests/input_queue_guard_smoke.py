"""Keyboard key-release fix: GLFW input queue guard wiring + host concurrency test.

The reported bug: a key pressed once and released sometimes stays "held" in the
game (the character keeps walking) - at random, with any key, and more often the
faster the keys are tapped. The upstream double-buffered queue in the glfw
submodule publishes an event's slot before writing the event body while the
consumer resets the slot counter right after draining, so a key release racing
the once-per-frame drain is read back as stale data (a phantom press) or wiped
before the game ever sees it.

Two layers keep that from happening:

  1. input_guard/aerix_input_queue_guard.c replaces the queue's
     push/dequeue/wait/wait_unlock with mutex-protected implementations, wired
     in through CMake COMPILE_DEFINITIONS on android_input_queue.c - the same
     "guard without editing the glfw submodule" pattern as glfw_android_guard.c.
  2. GameView.processKeyEvent no longer discards cancelled ACTION_UP events:
     the matching ACTION_DOWN already went to the game, so dropping the release
     (layout switch, focus loss mid-press) left the game holding a key the
     player had already let go of. Forwarding one is safe because GLFW ignores
     a release for a key that is not down.

The C harness hammers the queue from two threads and asserts that every
press/release pair arrives exactly once, in order, with its body intact, and
that the key ends released; it also covers wait wakeups, the flags token,
timed wait, overflow drop-oldest, and unicode payload ownership.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
jni = root / 'app_pojavlauncher/src/main/jni'
java = root / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch'


def read(path):
    return path.read_text(encoding='utf-8')


def test_wiring() -> None:
    cmake = read(jni / 'CMakeLists.txt')
    # The upstream queue primitives are renamed away so the guard can provide
    # the only remaining definitions - without these, the guard's symbols would
    # collide with the submodule's and the fix would not link.
    for needle in (
        '"_input_queue_push=aerixOriginalInputQueuePush"',
        '"_input_queue_dequeue=aerixOriginalInputQueueDequeue"',
        '"_input_queue_wait=aerixOriginalInputQueueWait"',
        '"_input_queue_timedwait=aerixOriginalInputQueueTimedWait"',
        '"_input_queue_wait_unlock=aerixOriginalInputQueueWaitUnlock"',
        '${AERIX_GLFW_SOURCE_DIR}/android_input_queue.c',
        'input_guard/aerix_input_queue_guard.c',
    ):
        assert needle in cmake, f'missing CMake wiring: {needle}'

    guard = read(jni / 'input_guard/aerix_input_queue_guard.c')
    for needle in (
        'void _input_queue_push(queue_top_t *top, input_event_t *event)',
        'void _input_queue_dequeue(queue_top_t *top, dequeue_callback_t cb)',
        'pthread_mutex_lock(&top->wait_mutex)',
        'pthread_cond_broadcast(&top->wait_cond)',
        # The publish must happen under the drain lock: slot-count-after-body is
        # what made releases disappear.
        'ring_append_locked(top, event)',
        # Overflow must shed the oldest event, never the newest release.
        'drop',
        'AERIX_RING_CAPACITY',
        # The flags/cursor wake must be observable by a sleeping pump.
        'AERIX_EVENT_TYPE_EMPTY',
    ):
        assert needle in guard, f'missing guard implementation detail: {needle}'

    # The wait's emptiness check and the wait itself must share the mutex that
    # push appends under, or an event's wakeup can still be lost between them.
    wait_body = guard.split('void _input_queue_wait(queue_top_t *top, dequeue_callback_t cb) {')[1]
    assert wait_body.index('pthread_mutex_lock(&top->wait_mutex)') < wait_body.index('pthread_cond_wait')
    assert wait_body.index('pthread_cond_wait') < wait_body.index('pthread_mutex_unlock')

    # The stale upstream implementations must no longer be reachable under their
    # original names (they only exist as aerixOriginal* now).
    assert 'aerixOriginalInputQueuePush' in cmake

    game_view = read(java / 'game/GameView.java')
    # The old code silently dropped cancelled releases:
    dropped = '(event.getFlags() & KeyEvent.FLAG_CANCELED) != 0) return true'
    assert dropped not in game_view, \
        'cancelled ACTION_UP events are still discarded - the game keeps a key the player released'
    # The forwarding path itself is unchanged: ACTION_UP still goes out as state 0.
    assert 'action == KeyEvent.ACTION_DOWN ? 1 : 0' in game_view
    assert 'FLAG_CANCELED' in game_view, 'the forwarding decision must stay documented'


def test_host_header_matches_submodule() -> None:
    """The stub struct must track the real header when the submodule is present."""
    real_header = root / 'glfw/src/android_input_queue.h'
    if not real_header.exists():
        return  # submodule not checked out; the stub is authoritative
    real = read(real_header)
    stub = read(root / 'tests/input_queue_stubs/android_input_queue.h')
    for needle in (
        'input_event_t events[512]',
        'pthread_mutex_t wait_mutex',
        'pthread_cond_t wait_cond',
        '_Atomic unsigned char index',
    ):
        assert needle in real, f'real header lost {needle}'
        assert needle in stub, f'stub header lost {needle}'
    # Everything after the mirrored comment must be identical.
    real_body = real.split('// Created by maks on 11.04.2026.', 1)[1]
    stub_body = stub.split('// Created by maks on 11.04.2026.', 1)[1]
    assert real_body == stub_body, 'stub android_input_queue.h drifted from the glfw submodule'


def test_c_guard_unit() -> None:
    src_guard = jni / 'input_guard/aerix_input_queue_guard.c'
    src_test = root / 'tests/input_queue_guard_test.c'
    stub_dir = root / 'tests/input_queue_stubs'
    with tempfile.TemporaryDirectory() as tmpdir:
        exe = Path(tmpdir) / 'input_queue_guard_test'
        base_cmd = [
            'gcc', '-std=c11', '-Wall', '-Wextra', '-Werror',
            f'-I{stub_dir}', str(src_guard), str(src_test),
            '-lpthread', '-o', str(exe),
        ]
        # LeakSanitizer (bundled with -fsanitize=address) turns a forgotten
        # free() of a dropped unicode payload into a test failure. Fall back to
        # a plain build where the sanitizer is unavailable.
        sanitized = True
        try:
            subprocess.run(base_cmd[:1] + ['-fsanitize=address'] + base_cmd[1:],
                           check=True, capture_output=True, text=True)
        except (subprocess.CalledProcessError, OSError):
            sanitized = False
            subprocess.run(base_cmd, check=True, capture_output=True, text=True)
        env = None
        if sanitized:
            import os
            env = dict(os.environ, ASAN_OPTIONS='detect_leaks=1')
        out = subprocess.run([str(exe)], check=True, capture_output=True, text=True, env=env)
        assert 'ALL PASSED' in out.stdout, out.stdout + out.stderr
        for needle in (
            'key ends released',
            'no lost wakeup',
            'kept the newest',
            'unicode payloads accounted for',
        ):
            assert needle in out.stdout, f'missing scenario output: {needle}\n{out.stdout}'


if __name__ == '__main__':
    test_wiring()
    test_host_header_matches_submodule()
    test_c_guard_unit()
    print('input_queue_guard_smoke: ALL PASSED')
