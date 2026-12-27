/*
 * Aerix Launcher UI layer for PojavLauncher.
 * The SPIRV-Tools entry points LWJGL 3.4.3 expects but libs/shaderc.aar does not export.
 *
 * Minecraft 26.4's RenderPearl validates every pipeline it compiles (PipelineValidator.validateSPIRV
 * -> SPV.spvContextCreate). LWJGL's `org.lwjgl.util.shaderc.SPV` class resolves ALL 55 of its entry
 * points in one `Functions` <clinit> and throws on the first one that is missing:
 *
 *     java.lang.NullPointerException: A required function is missing: spvSoftwareVersionString
 *
 * The shaderc we ship for Android (libs/shaderc.aar -> libshaderc.so, all four ABIs) is a
 * SPIRV-Tools *shared* build: it exports the core API (spvContextCreate, spvTextToBinary,
 * spvValidate, the optimizer, ... - 53 functions) but not the two version-reporting functions, and
 * not the separate reducer/fuzzer libraries that LWJGL's single-class binding also asks for. Every
 * version of Minecraft that reaches a shader compile then dies at class initialization, before a
 * single pipeline is created, which is exactly the "Initializing game" crash this file answers.
 *
 * This library is loaded *instead of* libshaderc.so for the SPIRV-Tools bindings
 * (-Dorg.lwjgl.shaderc.spirv_tools.libname, set in JavaRunner.java). It defines the 15 entry points
 * the AAR is missing and links against libshaderc.so, so a dlsym() on this library's handle falls
 * through to the real library for the other 40 - the Android dynamic linker searches a library's
 * dependencies, which is what makes a 15-symbol shim enough. `Shaderc` (shader compilation, used by
 * Sodium and older versions) keeps loading the real libshaderc.so directly and is untouched.
 *
 * The version strings report the shim, not the vendored SPIRV-Tools: nothing in Minecraft reads
 * them, they only have to exist. The reducer and fuzzer are the SPIR-V *testing* tools, built as
 * separate upstream libraries that this shaderc does not carry; their stubs create nothing and
 * change nothing, so a caller that reached one would get a null options object back instead of a
 * class-initialization crash. Minecraft's PipelineValidator uses only the core validator.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/* Opaque handles, exactly as spirv-tools/libspirv.h declares them. */
typedef struct spv_reducer_options_t* spv_reducer_options;
typedef struct spv_fuzzer_options_t* spv_fuzzer_options;

/*
 * The real libshaderc.so is a DT_NEEDED entry of this library (see CMakeLists.txt). Taking the
 * address of one of its entry points keeps the linker from dropping that dependency under
 * --as-needed, and the relocation resolves against the real library at load time - so dlsym() on
 * this library also finds the 40 functions defined there.
 */
extern void spvContextCreate(void);
static void* const aerix_shaderc_bridge_keep_libshaderc = (void*) &spvContextCreate;

__attribute__((used, visibility("default")))
void* aerix_shaderc_bridge_anchor(void) {
    return aerix_shaderc_bridge_keep_libshaderc;
}

/* --- SPIRV-Tools software version (source/software_version.cpp) ------------------------------- */

__attribute__((visibility("default")))
const char* spvSoftwareVersionString(void) {
    return "Aerix shaderc (SPIRV-Tools shared build seen through aerix_shaderc_bridge)";
}

__attribute__((visibility("default")))
const char* spvSoftwareVersionDetailsString(void) {
    return "Aerix shaderc bridge: the SPIRV-Tools version strings are not exported by the vendored "
           "libshaderc.so, so LWJGL gets this placeholder; the validator itself is the real one.";
}

/* --- SPIR-V reducer (upstream libSPIRV-Tools-reduce, not shipped) ------------------------------ */

__attribute__((visibility("default")))
spv_reducer_options spvReducerOptionsCreate(void) {
    return NULL;
}

__attribute__((visibility("default")))
void spvReducerOptionsDestroy(spv_reducer_options options) {
    (void) options;
}

__attribute__((visibility("default")))
void spvReducerOptionsSetStepLimit(spv_reducer_options options, uint32_t step_limit) {
    (void) options;
    (void) step_limit;
}

__attribute__((visibility("default")))
void spvReducerOptionsSetFailOnValidationError(spv_reducer_options options,
                                               bool fail_on_validation_error) {
    (void) options;
    (void) fail_on_validation_error;
}

__attribute__((visibility("default")))
void spvReducerOptionsSetTargetFunction(spv_reducer_options options, uint32_t target_function) {
    (void) options;
    (void) target_function;
}

/* --- SPIR-V fuzzer (upstream libSPIRV-Tools-fuzz, not shipped) -------------------------------- */

__attribute__((visibility("default")))
spv_fuzzer_options spvFuzzerOptionsCreate(void) {
    return NULL;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsDestroy(spv_fuzzer_options options) {
    (void) options;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsEnableReplayValidation(spv_fuzzer_options options) {
    (void) options;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsSetRandomSeed(spv_fuzzer_options options, uint32_t seed) {
    (void) options;
    (void) seed;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsSetReplayRange(spv_fuzzer_options options, int32_t replay_range) {
    (void) options;
    (void) replay_range;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsSetShrinkerStepLimit(spv_fuzzer_options options, uint32_t shrinker_step_limit) {
    (void) options;
    (void) shrinker_step_limit;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsEnableFuzzerPassValidation(spv_fuzzer_options options) {
    (void) options;
}

__attribute__((visibility("default")))
void spvFuzzerOptionsEnableAllPasses(spv_fuzzer_options options) {
    (void) options;
}
