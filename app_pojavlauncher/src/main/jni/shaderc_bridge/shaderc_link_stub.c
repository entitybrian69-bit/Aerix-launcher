/*
 * Link-only stand-in for libs/shaderc.aar's libshaderc.so.
 *
 * Nothing calls this: the file exists so that `aerix_shaderc_bridge` can be linked against a
 * library that records a DT_NEEDED of exactly "libshaderc.so" - the name the Android loader
 * resolves to the shaderc in the app's native library directory, and therefore the dependency edge
 * that lets a dlsym() on the bridge's handle reach the real SPIRV-Tools entry points.
 *
 * The AAR's own file is *named* libshaderc.so but its SONAME is "libshaderc_shared.so", which is
 * not a name on disk; linking against it directly would record that unusable name instead. The stub
 * is compiled with `-Wl,-soname,libshaderc.so` for exactly that reason, and it is deliberately not
 * a CMake target: everything CMake builds here is packaged into the APK, where a second
 * libshaderc.so would collide with the AAR's.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 */

void spvContextCreate(void) {
}
