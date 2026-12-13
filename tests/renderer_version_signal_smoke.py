#!/usr/bin/env python3
"""Wiring checks for "MobileGlues and Emesis do not work in 26.3".

Version-reading renderers (the bundled Emesis core picker and plugin cores like MobileGlues) choose
their compatibility core from the game version the launcher states via -Dpojav.mc.version and the
pojav.mc.version / emesis.mc.version environment variables. The launcher used to hand them the raw
profile id - "fabric-loader-0.19.5-26.3" - and a core picker that reads the first version-like
number sees the loader's 0.x and boots the pre-1.x core, which cannot run 26.3 at all.
ClientVersions.resolve skips a loader's 0.x exactly for this and answers "26.3".
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch'


def read(path):
    return path.read_text(encoding='utf-8')


runner = read(JAVA / 'utils/jre/GameRunner.java')
tail = runner.split('String rendererGameVersion =')[1]

# The value stated to the renderer is the resolved game version, not the profile id.
assert 'ClientVersions.resolve(versionId, versionId)' in tail, \
    'the version signal must be the resolved game version - loader profile ids lead version-guessing cores to the legacy core'
assert '-Dpojav.mc.version=" + rendererGameVersion' in tail, \
    'the -D form must carry the resolved game version'
assert 'Os.setenv("pojav.mc.version", rendererGameVersion, true)' in tail, \
    'the environment form must carry the resolved game version'
assert 'Os.setenv("emesis.mc.version", rendererGameVersion, true)' in tail, \
    'Emesis reads its own variable - it must be the resolved game version too'

# Still only for the renderers that read it, and still before the JVM starts.
assert 'activeRenderer instanceof net.kdt.pojavlaunch.aerix.bridge.AerixRendererPlugin' in tail
assert 'EmesisRenderSpec' in tail

# The resolver really skips loader versions - keep the tested behavior in view.
versions = read(JAVA / 'aerix/client/ClientVersions.java')
assert 'fabric-loader-0.19.5-26.3' in read(ROOT / 'tests/ClientVersionsSmokeTest.java'), \
    "the resolver's fixture pins exactly the failing profile id shape"

print('Renderer game-version signal wiring smoke test passed')
