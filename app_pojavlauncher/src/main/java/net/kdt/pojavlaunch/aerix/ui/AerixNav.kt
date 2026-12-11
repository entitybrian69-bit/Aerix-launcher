/*
 * Aerix Launcher UI layer for PojavLauncher.
 * Section state of the Aerix shell, kept outside the composition so it survives the Compose view being
 * recreated when a Pojav fragment (file selector, login, installer) is pushed and popped.
 * Plays the role of the Navigation3 back stacks of mirai-launcher-
 *   MiraiLauncher/src/main/java/com/movtery/zalithlauncher/viewmodel/ScreenBackStackViewModel.kt
 *   MiraiLauncher/src/main/java/com/movtery/zalithlauncher/ui/screens/main/MainScreen.kt (rail onNavigate)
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

package net.kdt.pojavlaunch.aerix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.aerix.bridge.AerixPreferences

object AerixNav {
    /** Settings tab ids (mirai NormalNavKey.Settings.*). */
    const val TAB_STYLES = "styles"
    const val TAB_RENDERER = "renderer"
    const val TAB_GAME = "game"
    const val TAB_PERFORMANCE = "performance"
    const val TAB_HAPTICS = "haptics"
    const val TAB_JAVA = "java"
    const val TAB_WALLPAPERS = "wallpapers"
    const val TAB_LAUNCHER = "launcher"
    const val TAB_CONTROLS = "controls"
    const val TAB_CONTROL_MANAGER = "control_manager"
    const val TAB_GAMEPAD = "gamepad"
    const val TAB_ABOUT = "about"
    /** Kept as an alias so existing callers open the Launcher tab. */
    const val TAB_APPEARANCE = TAB_LAUNCHER

    private val pageSections = setOf(
        LauncherSection.CREATE_INSTANCE,
        LauncherSection.INSTANCE_EDITOR,
        LauncherSection.QUICK_TOOLS,
        LauncherSection.JAR_EXECUTION,
        LauncherSection.INSTANCE_SELECTOR,
        LauncherSection.ADD_ACCOUNT,
        LauncherSection.OFFLINE_ACCOUNT,
        LauncherSection.AERIX_ACCOUNT,
        LauncherSection.FILES,
        LauncherSection.LOGS,
        LauncherSection.CONTRIBUTION_DETAIL
    )

    var section by mutableStateOf(LauncherSection.HOME)
        private set

    /** Last Settings tab other than Wallpapers, restored when the Settings rail entry is pressed. */
    var settingsTab by mutableStateOf(TAB_RENDERER)

    private val stack = ArrayList<LauncherSection>()
    private var initialized = false

    val canGoBack: Boolean
        get() = section in pageSections

    fun init() {
        if (initialized) return
        initialized = true
        // Migrate the short-lived FastClient sidebar destination to the unified Clients page.
        val last = if (AerixPreferences.lastSection == "FAST_CLIENT") "AERIX_CLIENT" else AerixPreferences.lastSection
        val saved = runCatching { LauncherSection.valueOf(last) }.getOrDefault(LauncherSection.HOME)
        section = if (saved in pageSections) LauncherSection.HOME else saved
    }

    fun isPage(target: LauncherSection): Boolean = target in pageSections

    /** Opens [target]. Pages remember where they were opened from; sections reset the page stack. */
    fun navigate(target: LauncherSection) {
        val apply = {
            if (target in pageSections) {
                if (section != target) {
                    stack.remove(target)
                    stack.add(section)
                }
            } else {
                stack.clear()
                AerixPreferences.saveLastSection(target.name)
            }
            section = target
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) apply() else Tools.runOnUiThread { apply() }
    }

    /** Leaves the current page. Returns false when a top-level section is shown. */
    fun back(): Boolean {
        if (section !in pageSections) return false
        val previous = if (stack.isEmpty()) fallbackFor(section) else stack.removeAt(stack.size - 1)
        section = previous
        if (previous !in pageSections) AerixPreferences.saveLastSection(previous.name)
        return true
    }

    /** Leaves every page and shows [target] (used after a page finished its job). */
    fun finishTo(target: LauncherSection) {
        stack.clear()
        navigate(target)
    }

    private fun fallbackFor(page: LauncherSection): LauncherSection = when (page) {
        LauncherSection.OFFLINE_ACCOUNT -> LauncherSection.ADD_ACCOUNT
        LauncherSection.ADD_ACCOUNT -> LauncherSection.ACCOUNTS
        LauncherSection.INSTANCE_EDITOR -> LauncherSection.LIBRARY
        LauncherSection.LOGS -> LauncherSection.SETTINGS
        LauncherSection.CONTRIBUTION_DETAIL -> LauncherSection.CONTRIBUTION
        else -> LauncherSection.HOME
    }
}
