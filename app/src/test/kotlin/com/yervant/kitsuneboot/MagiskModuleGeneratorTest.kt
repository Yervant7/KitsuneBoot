/*
 * Kitsune Boot - Boot Animation Maker for Android
 * Copyright (C) 2026 Yervant
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.yervant.kitsuneboot

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class MagiskModuleGeneratorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun buildModule(name: String, author: String, payload: ByteArray): Map<String, ByteArray> {
        val bootAnim = tmp.newFile("bootanimation.zip").apply { writeBytes(payload) }
        val out = ByteArrayOutputStream()
        MagiskModuleGenerator.createModule(bootAnim, name, author, out)

        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    private fun Map<String, ByteArray>.textOf(name: String) = getValue(name).toString(Charsets.UTF_8)

    @Test
    fun createModule_containsExpectedEntries() {
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val entries = buildModule("My Boot", "Yervant", payload)

        assertEquals(listOf("module.prop", "customize.sh", "bootanimation.zip"), entries.keys.toList())
        assertArrayEquals(payload, entries.getValue("bootanimation.zip"))
    }

    @Test
    fun createModule_writesModulePropWithSanitizedId() {
        val prop = buildModule("My Boot-Anim!", "Yervant", byteArrayOf(0)).textOf("module.prop")

        assertTrue(prop.contains("id=my_boot_anim_\n"))
        assertTrue(prop.contains("name=My Boot-Anim!\n"))
        assertTrue(prop.contains("author=Yervant\n"))
        assertTrue(prop.contains("versionCode=1\n"))
    }

    @Test
    fun createModule_fallsBackToDefaultIdWhenNameIsEmpty() {
        val prop = buildModule("", "Someone", byteArrayOf(0)).textOf("module.prop")

        assertTrue(prop.contains("id=custom_bootanimation\n"))
    }

    @Test
    fun createModule_customizeScriptMovesBootAnimationIntoTargetDir() {
        val script = buildModule("x", "y", byteArrayOf(0)).textOf("customize.sh")

        assertTrue(script.startsWith("SKIPUNZIP=0\n"))
        assertTrue(script.contains("mv \"\$MODPATH/bootanimation.zip\" \"\$TARGET_DIR/bootanimation.zip\""))
        assertTrue(script.contains("set_perm \"\$TARGET_DIR/bootanimation.zip\" 0 0 0644"))
    }
}
