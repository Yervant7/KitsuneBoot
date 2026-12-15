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

/**
 * Re-orders frames that arrive out of order from parallel workers so they can be written
 * strictly in ascending index order. Duplicated indices are handed to [onDrop] instead of
 * being retained forever.
 */
internal class FrameSequencer<T>(private val onDrop: (T) -> Unit) {
    private val pending = HashMap<Int, T>()
    private var next = 0

    /** Accepts [frame] and returns the frames that are now ready, in order (possibly empty). */
    fun offer(index: Int, frame: T): List<T> {
        if (index < next || pending.containsKey(index)) {
            onDrop(frame)
            return emptyList()
        }
        pending[index] = frame
        var ready: MutableList<T>? = null
        while (true) {
            val value = pending.remove(next) ?: break
            val list = ready ?: ArrayList<T>().also { ready = it }
            list.add(value)
            next++
        }
        return ready ?: emptyList()
    }

    /** Removes and returns every frame still waiting (e.g. to release their buffers). */
    fun drain(): List<T> {
        val rest = pending.values.toList()
        pending.clear()
        return rest
    }
}
