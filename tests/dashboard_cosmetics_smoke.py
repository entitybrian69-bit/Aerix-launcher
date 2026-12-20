#!/usr/bin/env python3
"""The Cosmetics tab in the launcher's left rail must stay wired end to end.

The dashboard Cosmetics page (LauncherSection.COSMETICS) is the outside-game
surface for the whole cosmetics universe: it writes the same AerixClientStore
slot preferences as the in-game Client menu and runs the same
syncCapeAssetsToAllClientInstances, so equipping from the launcher applies to
every Aerix Client instance and hot-reloads while a game is running.

Run: python3 tests/dashboard_cosmetics_smoke.py
"""
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RAIL = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                    "net", "kdt", "pojavlaunch", "aerix", "ui", "AerixNavigationRail.kt")
SHELL = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                     "net", "kdt", "pojavlaunch", "aerix", "ui", "AerixLauncherScreen.kt")
SCREEN = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                      "net", "kdt", "pojavlaunch", "aerix", "ui", "screens", "CosmeticsScreen.kt")
STORE = os.path.join(ROOT, "app_pojavlauncher", "src", "main", "java",
                     "net", "kdt", "pojavlaunch", "aerix", "client", "AerixClientStore.kt")

failures = []


def check(cond, msg):
    if not cond:
        failures.append(msg)


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


def main():
    rail = read(RAIL)
    shell = read(SHELL)
    screen = read(SCREEN)
    store = read(STORE)

    # 1. The section exists and is a top-level rail destination (not a page).
    check("COSMETICS," in rail, "LauncherSection must declare COSMETICS")
    check('aerix_ic_style_outlined, "Cosmetics"' in rail,
          "the left rail must show a Cosmetics item")
    check("onNavigate(LauncherSection.COSMETICS)" in rail,
          "the Cosmetics rail item must navigate to LauncherSection.COSMETICS")

    # 2. The shell renders the screen for the section and imports it.
    check("LauncherSection.COSMETICS -> CosmeticsScreen(activity)" in shell,
          "AerixLauncherScreen must map COSMETICS to CosmeticsScreen")
    check("import net.kdt.pojavlaunch.aerix.ui.screens.CosmeticsScreen" in shell,
          "AerixLauncherScreen must import CosmeticsScreen")

    # 3. The page covers every slot of the universe.
    for slot in ("equippedCapeId", "equippedHeadId", "equippedPetId",
                 "equippedTrailId", "equippedEmoteId", "equippedFistId"):
        check(slot in screen, "CosmeticsScreen must equip the %s slot" % slot)
    for catalog in ("backItems", "heads", "pets", "trails", "emotes", "fists"):
        check(catalog in screen, "CosmeticsScreen must list the %s catalog" % catalog)

    # 4. Equip writes through the shared store and syncs every instance, like
    #    the profile page does - one state, three surfaces.
    check("AerixClientStore.persist()" in screen,
          "CosmeticsScreen must persist the store after equipping")
    check("syncCapeAssetsToAllClientInstances" in screen,
          "CosmeticsScreen must sync all Aerix instances after equipping")
    check("synchronized(AerixClientCosmetics)" in screen,
          "the sync must take the AerixClientCosmetics monitor like SocialProfileScreen")
    check("AerixClientStore.init(" in screen,
          "CosmeticsScreen must init the store before reading it")
    check("CAPE_NONE" in screen, "CosmeticsScreen must support taking a slot off")

    # 5. Locked capes stay locked on the dashboard too.
    check("canEquipCape" in screen, "CosmeticsScreen must honour canEquipCape locks")

    # 6. The store still owns all six slot keys the page writes.
    for slot in ("equippedCapeId", "equippedHeadId", "equippedPetId",
                 "equippedTrailId", "equippedEmoteId", "equippedFistId"):
        check(("var %s" % slot) in store, "AerixClientStore must declare %s" % slot)

    if failures:
        print("FAIL: dashboard Cosmetics tab is incomplete:")
        for msg in failures:
            print("  - " + msg)
        return 1
    print("PASS: left-rail Cosmetics tab -> CosmeticsScreen -> store + instance sync")
    return 0


if __name__ == "__main__":
    sys.exit(main())
