package com.nnk218.il2cppdumper.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExporterFridaScriptTest {

    private fun tempDir(): File = File(System.getProperty("java.io.tmpdir"), "frida-test-" + System.nanoTime())

    @Test
    fun writesScriptWithHooks() {
        val dir = tempDir()
        try {
            val hooks = listOf(
                FridaHook("Game.Player.Health", 0x1A2B3C4L),
                FridaHook("Game.Player.GetName", 0xDEADBEEFL),
            )
            val out = Exporter.writeFridaScript(dir, hooks)

            assertEquals("frida_hooks.js", out.name)
            val text = out.readText()

            // header + module resolution
            assertTrue(text.contains("Module.findBaseAddress('libil2cpp.so')"))
            assertTrue(text.contains("Interceptor.attach"))
            assertTrue(text.contains("'use strict';"))

            // one hook() line per entry, offsets in lowercase hex
            assertTrue(text.contains("hook(\"Game.Player.Health\", 0x1a2b3c4);"))
            assertTrue(text.contains("hook(\"Game.Player.GetName\", 0xdeadbeef);"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun escapesQuotesAndBackslashesInNames() {
        val dir = tempDir()
        try {
            val hooks = listOf(FridaHook("Quote\"In\"Name\\Path", 0x1234L))
            val text = Exporter.writeFridaScript(dir, hooks).readText()
            assertTrue(text.contains("hook(\"Quote\\\"In\\\"Name\\\\Path\", 0x1234);"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun emptyHooksStillProduceValidScript() {
        val dir = tempDir()
        try {
            val text = Exporter.writeFridaScript(dir, emptyList()).readText()
            assertTrue(text.contains("'use strict';"))
            // function definition present, but no hook(...) call lines
            assertTrue(text.contains("function hook("))
            assertFalse(text.contains("hook(\""))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun customLibraryNameIsUsed() {
        val dir = tempDir()
        try {
            val hooks = listOf(FridaHook("A.B", 0x10L))
            val text = Exporter.writeFridaScript(dir, hooks, libraryName = "libGame.so").readText()
            assertTrue(text.contains("Module.findBaseAddress('libGame.so')"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
