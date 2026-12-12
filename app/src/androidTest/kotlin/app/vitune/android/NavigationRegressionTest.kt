package app.vitune.android

import android.app.LocaleManager
import android.os.LocaleList
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationRegressionTest {
    @Test
    fun repeatedNavigationKeepsLabelsAndSettingsStable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags("pt-BR")
        // The app shows Portuguese; read expected texts in Portuguese too, whatever language the test context resolved first.
        val strings = context.createConfigurationContext(
            android.content.res.Configuration(context.resources.configuration).apply { setLocales(LocaleList.forLanguageTags("pt-BR")) }
        )
        val device = UiDevice.getInstance(instrumentation)
        Configurator.getInstance().setWaitForIdleTimeout(300)
        ActivityScenario.launch(MainActivity::class.java).use {
            fun tab(label: String) {
                val button = requireNotNull(device.wait(Until.findObject(By.desc(label)), 20000)) { "Missing navigation: " + label }
                assertNotNull("Missing navigation: " + label, button)
                button.click()
                device.waitForIdle(300)
                assertTrue("App disappeared after " + label,
                    device.wait(Until.hasObject(By.pkg(context.packageName)), 5000))
            }
            fun capture(name: String) {
                val path = "/data/local/tmp/vitune-navigation/" + name + ".png"
                runCatching {
                    device.executeShellCommand("mkdir -p /data/local/tmp/vitune-navigation")
                    device.executeShellCommand("screencap -p " + path)
                    if ((device.executeShellCommand("stat -c %s " + path).trim().toLongOrNull() ?: 0L) <= 0L)
                        println("OPTIONAL_SCREENSHOT_UNAVAILABLE")
                }.onFailure { println("OPTIONAL_SCREENSHOT_UNAVAILABLE") }
            }
            repeat(6) {
                tab("Configurações")
                assertFalse("Settings back arrow visible", device.hasObject(By.desc(strings.getString(R.string.navigation_back))))
                val appearance = requireNotNull(device.wait(Until.findObject(By.text("Aparência")), 10000))
                assertNotNull(appearance)
                assertEquals("Repeated Appearance heading", 1, device.findObjects(By.text("Aparência")).size)
                appearance.click()
                device.waitForIdle(300)
                assertEquals(1, device.findObjects(By.text("Aparência")).size)
                assertTrue("Appearance settings blank", device.wait(Until.hasObject(By.text(strings.getString(R.string.color_source))), 5000))
                requireNotNull(device.findObject(By.text("Player"))).click()
                assertTrue("Player settings blank", device.wait(Until.hasObject(By.text(strings.getString(R.string.persistent_queue))), 5000))
                requireNotNull(device.findObject(By.text("Aparência"))).click()
                assertTrue("Appearance settings failed to return", device.wait(Until.hasObject(By.text(strings.getString(R.string.color_source))), 5000))
                tab("Configurações") // reselecting the current tab must be safe
                tab("Offline")
                tab("Rádio")
                tab("Início")
            }
            assertFalse("Explore still in bottom bar", device.hasObject(By.desc("Explorar")))
            tab("Rádio")
            assertTrue("Radio discover missing", device.wait(Until.hasObject(By.text("Descobrir")), 10000))
            requireNotNull(device.findObject(By.text("Minhas rádios"))).click()
            // Either the empty message or at least one saved station (hearts are filled), within 5 s.
            assertTrue("Saved stations view blank", (1..10).any {
                device.wait(Until.hasObject(By.text(strings.getString(R.string.radio_empty_saved))), 250) ||
                    device.wait(Until.hasObject(By.desc(strings.getString(R.string.radio_saved))), 250)
            })
            requireNotNull(device.findObject(By.text("Descobrir"))).click()
            assertTrue("Radio categories missing", device.wait(Until.hasObject(By.text("Sertanejo")), 5000))
            // Stations come from the internet; wait for them or for the offline message, whichever shows.
            device.wait(Until.hasObject(By.desc(strings.getString(R.string.radio_save))), 20000)
            capture("radio-discover")
            tab("Configurações")
            assertTrue("Appearance tab did not become visible", device.wait(Until.hasObject(By.text("Aparência")), 10000))
            assertEquals(1, device.findObjects(By.text("Aparência")).size)
            capture("settings-compact")
            assertTrue("Menu button missing in settings", device.hasObject(By.desc("Abrir menu lateral")))
            fun openDrawerFromHome() {
                tab("Início")
                requireNotNull(device.wait(Until.findObject(By.desc("Abrir menu lateral")), 5000)).click()
                assertTrue("Drawer did not open from menu button", device.wait(Until.hasObject(By.text("Sua biblioteca")), 5000))
                device.waitForIdle(500)
            }
            openDrawerFromHome()
            assertFalse("Drawer subtitle still visible", device.hasObject(By.text("Tudo o que você guardou")))
            assertFalse("Settings shortcut still in drawer", device.findObjects(By.desc("Configurações"))
                .any { it.visibleBounds.centerY() < device.displayHeight - 300 })
            assertTrue("Downloads missing in drawer", device.hasObject(By.text("Downloads")))
            assertFalse("Drawer close button visible", device.hasObject(By.desc(strings.getString(R.string.navigation_close_menu))))
            assertFalse("Removed songs entry still visible", device.hasObject(By.text("Músicas")))
            assertTrue("Offline still visible in drawer", device.findObjects(By.text("Offline"))
                .none { it.visibleBounds.centerY() < device.displayHeight * 3 / 4 })
            val library = requireNotNull(device.findObject(By.text("Sua biblioteca"))).visibleBounds
            device.swipe(library.right, device.displayHeight / 3, 30, device.displayHeight / 3, 35)
            assertTrue("Drawer did not close on drag", device.wait(Until.gone(By.text("Sua biblioteca")), 5000))
            // Open by dragging from the left edge (just inside Android's Back area), and close from the middle of the sheet.
            val edgeDensity = context.resources.displayMetrics.density
            // The drag strip starts where Android's Back gesture area ends: ~0 with buttons, ~24 dp with gestures.
            val gestureNav = device.executeShellCommand("settings get secure navigation_mode").trim() == "2"
            val edgeX = ((if (gestureNav) 40 else 12) * edgeDensity).toInt()
            val edgeY = device.displayHeight / 3
            device.swipe(edgeX, edgeY, device.displayWidth - 12, edgeY, 35)
            assertTrue("Drawer did not open from edge", device.wait(Until.hasObject(By.text("Sua biblioteca")), 5000))
            device.waitForIdle(500)
            device.swipe(device.displayWidth / 2, device.displayHeight / 2, 10, device.displayHeight / 2, 35)
            assertTrue("Drawer did not close from middle", device.wait(Until.gone(By.text("Sua biblioteca")), 5000))
            openDrawerFromHome()
            capture("drawer")
            requireNotNull(device.findObject(By.text("Playlists"))).click()
            assertTrue(device.wait(Until.hasObject(By.text(strings.getString(R.string.new_playlist))), 5000))
            assertFalse("Favorites displayed among playlists", device.hasObject(By.text("Favoritos")))
            assertTrue("Offline displayed among playlists", device.findObjects(By.text("Offline"))
                .none { it.visibleBounds.centerY() < device.displayHeight * 3 / 4 })
            assertFalse("History displayed among playlists", device.hasObject(By.text("Histórico")))
            assertFalse("Top playlist displayed", device.hasObject(By.textContains("Meu top")))
            tab("Offline")
            assertTrue("Offline screen did not open", device.wait(Until.hasObject(By.text(strings.getString(R.string.enqueue))), 5000))
            openDrawerFromHome()
            capture("library-with-offline")
            device.pressBack()
            assertTrue(device.wait(Until.gone(By.text("Sua biblioteca")), 5000))

            // Downloads now lists only songs saved as files on the phone, not the player's cache.
            openDrawerFromHome()
            requireNotNull(device.findObject(By.text("Downloads"))).click()
            assertTrue("Downloads header missing",
                device.wait(Until.hasObject(By.text(strings.getString(R.string.device_downloads_header))), 5000))
            assertTrue(device.hasObject(By.text(strings.getString(R.string.device_downloads_header_detail))))
            assertFalse("Old downloads header still visible", device.hasObject(By.text("Baixadas pelo ViTune")))
            capture("downloads")
            tab("Início")

            device.executeShellCommand("settings put system font_scale 1.5")
            try {
                tab("Offline")
                tab("Configurações")
                val nav = requireNotNull(device.wait(Until.findObject(By.desc("Configurações")), 10000))
                val labels = device.findObjects(By.text("Configurações"))
                assertTrue(labels.isNotEmpty())
                val label = labels.maxBy { it.visibleBounds.bottom }
                val density = context.resources.displayMetrics.density
                assertTrue("Bottom label wraps to multiple lines", label.visibleBounds.height() <= 24 * density)
                assertTrue("Label extends beyond button", label.visibleBounds.bottom <= nav.visibleBounds.bottom)
                capture("settings-large-font")
            } finally {
                device.executeShellCommand("settings put system font_scale 1.0")
            }
        }
    }
}
