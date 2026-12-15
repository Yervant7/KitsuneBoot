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

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Guards against adding a string to one locale and forgetting the other. */
class StringResourcesParityTest {

    private val resDir = File("src/main/res")

    private fun keysOf(folder: String): Set<String> {
        val file = File(resDir, "$folder/strings.xml")
        require(file.exists()) { "Missing ${file.absolutePath}" }
        return Regex("""<string\s+name="([^"]+)"""")
            .findAll(file.readText(Charsets.UTF_8))
            .map { it.groupValues[1] }
            .toSet()
    }

    @Test
    fun portugueseHasEveryDefaultString() {
        val missing = keysOf("values") - keysOf("values-pt")
        assertEquals("Strings missing in values-pt: $missing", emptySet<String>(), missing)
    }

    @Test
    fun defaultHasEveryPortugueseString() {
        val extra = keysOf("values-pt") - keysOf("values")
        assertEquals("Strings only in values-pt: $extra", emptySet<String>(), extra)
    }
}
