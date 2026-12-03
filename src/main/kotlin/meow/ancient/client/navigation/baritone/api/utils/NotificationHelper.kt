/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.api.utils

import org.apache.commons.lang3.SystemUtils
import java.awt.Image
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.io.IOException

open class NotificationHelper {
    companion object {
        private var trayIcon: TrayIcon? = null

        @JvmStatic fun notify(text: String, error: Boolean) {
            if (SystemUtils.IS_OS_WINDOWS) windows(text, error)
            else if (SystemUtils.IS_OS_MAC_OSX) mac(text)
            else if (SystemUtils.IS_OS_LINUX) linux(text)
        }

        private fun windows(text: String, error: Boolean) {
            if (SystemTray.isSupported()) {
                try {
                    if (trayIcon == null) {
                        val tray = SystemTray.getSystemTray()
                        val image: Image = Toolkit.getDefaultToolkit().createImage("")
                        trayIcon = TrayIcon(image, "Ancient")
                        trayIcon!!.isImageAutoSize = true
                        trayIcon!!.toolTip = "Ancient"
                        tray.add(trayIcon)
                    }
                    trayIcon!!.displayMessage("Ancient", text, if (error) TrayIcon.MessageType.ERROR else TrayIcon.MessageType.INFO)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            } else println("SystemTray is not supported")
        }

        private fun mac(text: String) {
            val processBuilder = ProcessBuilder()
            processBuilder.command("osascript", "-e", "display notification \"$text\" with title \"Ancient\"")
            try { processBuilder.start() } catch (e: IOException) { e.printStackTrace() }
        }

        private fun linux(text: String) {
            val processBuilder = ProcessBuilder()
            processBuilder.command("notify-send", "-a", "Ancient", text)
            try { processBuilder.start() } catch (e: IOException) { e.printStackTrace() }
        }
    }
}
