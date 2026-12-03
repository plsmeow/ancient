package meow.ancient.client.command

import com.mojang.brigadier.context.StringRange
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeFile
import meow.ancient.client.navigation.baritone.command.argument.ArgConsumer
import meow.ancient.client.navigation.baritone.command.argument.CommandArguments
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.command.ExampleBaritoneControl
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import java.nio.file.Files
import java.lang.reflect.Proxy
import java.util.stream.Stream

class ClientCommandRouterTest {
    companion object {
        @BeforeClass @JvmStatic fun initializeRegistries() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test fun sharedPrefixKeepsRegisteredAncientCommandsAndAliases() {
        val registered = setOf("bprefix", "prefix", "p")
        for (name in registered) {
            assertEquals(CommandRoute.ANCIENT, ClientCommandRouter.match(".$name ,", ".", ".", registered::contains)?.route)
        }
        assertEquals(CommandRoute.ANCIENT, ClientCommandRouter.match(".  bprefix ,", ".", ".", registered::contains)?.route)
        assertEquals(CommandRoute.BARITONE, ClientCommandRouter.match(".goto 1 2", ".", ".", registered::contains)?.route)
        assertEquals(CommandRoute.BARITONE, ClientCommandRouter.match(".unknown", ".", ".", registered::contains)?.route)
    }

    @Test fun longestActivePrefixWinsRegardlessOfCommandName() {
        assertEquals(CommandRoute.ANCIENT, ClientCommandRouter.match("..goto", "..", ".") { false }?.route)
        assertEquals(CommandRoute.BARITONE, ClientCommandRouter.match("..bprefix", ".", "..") { true }?.route)
        assertEquals(CommandRoute.ANCIENT, ClientCommandRouter.match(".help", ".", null) { true }?.route)
        assertNull(ClientCommandRouter.match("hello", ".", ",") { true })
    }

    @Test fun supplementaryUnicodePrefixUsesFullUtf16ReplacementOffsets() {
        val prefix = "\uD83E\uDDED"
        assertTrue(SettingsUtil.isValidRoutingPrefix(prefix))
        assertEquals(CommandRoute.BARITONE, ClientCommandRouter.match("${prefix}goto", ".", prefix) { false }?.route)
        val input = "${prefix}goxo remaining"
        val result = BaritoneSuggestionProvider.suggestions(input, prefix.length + 2, prefix) { raw ->
            assertEquals("go", raw)
            Stream.of("goto")
        }
        assertEquals("${prefix}goto remaining", result.list.single().apply(input))
        var called = false
        assertTrue(BaritoneSuggestionProvider.suggestions(input, 1, prefix) {
            called = true
            Stream.of("goto")
        }.isEmpty)
        assertFalse(called)
    }

    @Test fun middleCursorReplacesOnlyCurrentArgumentAndClosesStream() {
        val input = ",set flyspead 2"
        var closed = false
        val result = BaritoneSuggestionProvider.suggestions(input, 10, ",") { raw ->
            assertEquals("set flysp", raw)
            Stream.of("flySpeed").onClose { closed = true }
        }
        assertEquals(StringRange.between(5, 13), result.range)
        assertEquals(",set flySpeed 2", result.list.single().apply(input))
        assertTrue(closed)
    }

    @Test fun emptyAndTrailingArgumentsPreserveRawWhitespaceAndRightHandText() {
        for (input in listOf(",set ", ",set  value")) {
            val result = BaritoneSuggestionProvider.suggestions(input, 5, ",") { raw ->
                assertEquals("set ", raw)
                Stream.of("prefix")
            }
            assertEquals(StringRange.at(5), result.range)
            assertEquals(",set prefix${input.substring(5)}", result.list.single().apply(input))
        }
        val root = BaritoneSuggestionProvider.suggestions(",", 1, ",") { raw ->
            assertEquals("", raw)
            Stream.of("help")
        }
        assertEquals(",help", root.list.single().apply(","))
        assertTrue(BaritoneSuggestionProvider.suggestions(",set ", 5, ",") { throw IllegalArgumentException("invalid") }.isEmpty)
    }

    @Test fun invalidRoutingPrefixesAndFlySpeedsNeverMutateSettings() {
        val settings = Settings()
        for (prefix in listOf("", "ab", "/", " ", "\t", "\u00A0", "\u0001", "\uD800")) {
            val previous = settings.prefix.value
            try {
                SettingsUtil.parseAndApply(settings, "prefix", prefix)
                fail("Accepted invalid prefix")
            } catch (_: IllegalArgumentException) {
                assertEquals(previous, settings.prefix.value)
            }
        }
        for (raw in listOf("NaN", "Infinity", "-Infinity", "0.09", "40.01", "-2", "0")) {
            val previous = settings.flySpeed.value
            try {
                SettingsUtil.parseAndApply(settings, "flyspeed", raw)
                fail("Accepted invalid fly speed: $raw")
            } catch (_: IllegalArgumentException) {
                assertEquals(previous, settings.flySpeed.value, 0.0)
            }
        }
        for (raw in listOf("0.1", "2", "40")) {
            SettingsUtil.parseAndApply(settings, "flyspeed", raw)
            assertEquals(raw.toDouble(), settings.flySpeed.value, 0.0)
        }
        SettingsUtil.parseAndApply(settings, "flySpeed", "3.5")
        assertEquals(3.5, settings.flySpeed.value, 0.0)
    }

    @Test fun navigationGuardsLeaveHelpSettingsAndExecutionControlsAvailable() {
        for (name in listOf("help", "set", "pause", "resume", "cancel", "forcecancel")) {
            assertFalse(ExampleBaritoneControl.startsNavigation(name, null))
        }
        assertTrue(ExampleBaritoneControl.startsNavigation("fly", "1"))
        assertTrue(ExampleBaritoneControl.startsNavigation("elytra", null))
        assertFalse(ExampleBaritoneControl.startsNavigation("elytra", "supported"))
        assertFalse(ExampleBaritoneControl.startsNavigation("goal", "clear"))
        assertTrue(ExampleBaritoneControl.startsNavigation("waypoints", "goto"))
        assertTrue(ExampleBaritoneControl.startsNavigation("sel", "paste"))
        assertFalse(ExampleBaritoneControl.startsNavigation("sel", "clear"))
    }

    @Test fun missingDirectoryTabCompleteReturnsEmptyStream() {
        val root = Files.createTempDirectory("ancient-missing-dir")
        val missing = root.resolve("schematics").toFile()
        try {
            val manager = Proxy.newProxyInstance(ICommandManager::class.java.classLoader, arrayOf(ICommandManager::class.java)) { _, _, _ ->
                throw AssertionError("Unexpected command manager call")
            } as ICommandManager
            val consumer = ArgConsumer(manager, CommandArguments.from("", true))
            RelativeFile.tabComplete(consumer, missing).use { stream ->
                assertEquals(0L, stream.count())
            }
        } finally {
            Files.deleteIfExists(root)
        }
    }
}
