#!/usr/bin/env python3
"""Wiring checks for "the offline account's custom skin shows as the default Alex skin on 26.3".

26.x-era authlib (7.x) builds its service URLs from the discovery document, whose endpoints the
bundled authlib-injector rewrites to http://<api-root>/https/<upstream-host>/<path>, and fetches
them with its own HTTP client - the agent's in-process filters never see the request. Those
requests landed on the skin server still wearing the /https/<host> passthrough prefix, fell through
to the offline proxy's 204, and the game fell back to the default Alex skin - while older versions
(plain Yggdrasil paths) kept working. The server now folds the passthrough form onto the same
routes, and the functional offline test exercises the 26.x shapes.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
server = (ROOT / 'app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/aerix/bridge/AerixSkinServer.kt').read_text(encoding='utf-8')
offline = (ROOT / 'tests/AerixSkinServerOfflineTest.kt').read_text(encoding='utf-8')

# 1. The passthrough form is unwrapped before routing, with the injector's host table.
assert 'private fun unwrapPassthrough(path: String): String' in server, \
    'the skin server must fold /https/<host>/<path> back onto its plain routes'
for host, alias in [
    ('sessionserver.mojang.com', 'sessionserver'),   # getProfileById - the skin-carrying lookup
    ('api.minecraftservices.com', 'minecraftservices'),  # 26.x "my profile" skins[] flow
    ('api.mojang.com', 'api'),
    ('authserver.mojang.com', 'authserver'),
    ('skins.minecraft.net', 'skins'),
    ('textures.minecraft.net', 'textures'),
]:
    assert '"%s" to "%s"' % (host, alias) in server, \
        'the passthrough host table must map %s like the injector does' % host

# The request path is normalized where it enters the router, so every route (including the
# offline proxy's upstream resolution) sees one shape.
assert 'route(Request(method, unwrapPassthrough(path), query, headers, body)' in server, \
    'the normalized path must be what reaches the router'

# 2. The texture endpoint accepts the discovery getTexture template shape (/texture/<id>) too.
assert 'path.startsWith("/textures/") || path.startsWith("/texture/")' in server
assert '/textures/" + tail.substring("/texture/".length)' in server, \
    'passthrough texture URLs in the /texture/<id> shape must resolve to the served bytes'

# 3. The functional offline test pins the 26.x shapes end to end.
assert '/https/sessionserver.mojang.com/session/minecraft/profile/' in offline, \
    'the offline test must fetch a profile in the 26.x passthrough form'
assert '/https/api.minecraftservices.com/minecraft/profile' in offline, \
    'the offline test must fetch the services profile in the passthrough form'

print('26.x skin server passthrough wiring smoke test passed')
