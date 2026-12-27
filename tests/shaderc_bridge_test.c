/*
 * Host-side behaviour test for jni/shaderc_bridge/aerix_shaderc_bridge.c.
 *
 * The bridge only works if a dlsym() on its handle falls through to its DT_NEEDED libshaderc.so for
 * the SPIRV-Tools entry points it does not define itself. That is exactly what LWJGL's SPV class
 * does (`apiGetFunctionAddress(SHADERC, "spvContextCreate")`, one lookup per function, all in one
 * class initializer), so this harness loads the built bridge the same way and asks for every symbol
 * the class asks for - the 15 the bridge adds and two that must come from the fake library it is
 * linked against.
 *
 * Built and run by tests/shaderc_bridge_smoke.py, which links the bridge against a fake
 * libshaderc.so so the fall-through is observed without an Android device.
 */
#include <dlfcn.h>
#include <stdio.h>
#include <string.h>

/* The 15 entry points LWJGL 3.4.3's SPV resolves and libs/shaderc.aar's libshaderc.so lacks. */
static const char* const AERIX_BRIDGE_SYMBOLS[] = {
    "spvSoftwareVersionString",
    "spvSoftwareVersionDetailsString",
    "spvReducerOptionsCreate",
    "spvReducerOptionsDestroy",
    "spvReducerOptionsSetStepLimit",
    "spvReducerOptionsSetFailOnValidationError",
    "spvReducerOptionsSetTargetFunction",
    "spvFuzzerOptionsCreate",
    "spvFuzzerOptionsDestroy",
    "spvFuzzerOptionsEnableReplayValidation",
    "spvFuzzerOptionsSetRandomSeed",
    "spvFuzzerOptionsSetReplayRange",
    "spvFuzzerOptionsSetShrinkerStepLimit",
    "spvFuzzerOptionsEnableFuzzerPassValidation",
    "spvFuzzerOptionsEnableAllPasses",
};

/* Supplied by the library the bridge depends on, never by the bridge itself. */
static const char* const INHERITED_SYMBOLS[] = {
    "spvContextCreate",
    "spvTargetEnvDescription",
};

static int g_failures;

static void* require(void* lib, const char* name) {
    dlerror();
    void* symbol = dlsym(lib, name);
    if (symbol == NULL) {
        const char* error = dlerror();
        printf("FAIL: %s is not visible through the bridge handle (%s)\n",
               name, error == NULL ? "no error" : error);
        g_failures++;
    }
    return symbol;
}

int main(int argc, char** argv) {
    if (argc < 2) {
        printf("usage: %s <path to libaerix_shaderc_bridge.so>\n", argv[0]);
        return 2;
    }

    void* lib = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    if (lib == NULL) {
        printf("FAIL: cannot load %s: %s\n", argv[1], dlerror());
        return 1;
    }

    for (size_t i = 0; i < sizeof(AERIX_BRIDGE_SYMBOLS) / sizeof(AERIX_BRIDGE_SYMBOLS[0]); i++) {
        require(lib, AERIX_BRIDGE_SYMBOLS[i]);
    }
    for (size_t i = 0; i < sizeof(INHERITED_SYMBOLS) / sizeof(INHERITED_SYMBOLS[0]); i++) {
        require(lib, INHERITED_SYMBOLS[i]);
    }

    /* LWJGL uses the version string as a plain String; it only has to exist and be printable. */
    const char* (*version)(void) = (const char* (*)(void)) require(lib, "spvSoftwareVersionString");
    if (version != NULL) {
        const char* text = version();
        if (text == NULL || text[0] == '\0') {
            printf("FAIL: spvSoftwareVersionString() must return a non-empty string\n");
            g_failures++;
        }
    }

    /* The fuzzer/reducer options are stubs: they must answer, not crash, if anything ever calls. */
    void* (*reducerCreate)(void) = (void* (*)(void)) require(lib, "spvReducerOptionsCreate");
    void* (*fuzzerCreate)(void) = (void* (*)(void)) require(lib, "spvFuzzerOptionsCreate");
    if (reducerCreate != NULL && fuzzerCreate != NULL) {
        if (reducerCreate() != NULL || fuzzerCreate() != NULL) {
            printf("FAIL: the reducer/fuzzer stubs must return NULL, not an unusable handle\n");
            g_failures++;
        }
    }

    dlclose(lib);

    if (g_failures != 0) {
        printf("%d check(s) failed\n", g_failures);
        return 1;
    }
    printf("ALL PASSED\n");
    return 0;
}
