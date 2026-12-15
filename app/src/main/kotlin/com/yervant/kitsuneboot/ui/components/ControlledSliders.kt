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

package com.yervant.kitsuneboot.ui.components

import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * A [Slider] whose value is owned by the caller (e.g. a ViewModel).
 *
 * Wraps the state-based Material3 overload. The state is recreated when [valueRange] or [steps]
 * change, and re-synchronised with [value] after every composition, so the caller stays the
 * single source of truth.
 */
@Composable
internal fun ControlledSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0
) {
    val state = remember(valueRange, steps) { SliderState(value, steps, valueRange) }
    SideEffect {
        if (state.value != value) state.value = value
    }
    Slider(
        state = state,
        onValueChange = {
            state.value = it
            onValueChange(it)
        },
        modifier = modifier,
        enabled = enabled
    )
}

/**
 * A [RangeSlider] whose range is owned by the caller. See [ControlledSlider].
 */
@Composable
internal fun ControlledRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0
) {
    val state = remember(valueRange, steps) {
        RangeSliderState(value.start, value.endInclusive, steps, valueRange)
    }
    SideEffect {
        state.syncTo(value)
    }
    RangeSlider(
        state = state,
        onValueChange = {
            state.syncTo(it)
            onValueChange(it)
        },
        modifier = modifier,
        enabled = enabled
    )
}

// RangeSliderState coerces each thumb against the other one, so the end thumb is written twice
// to make the result independent of the direction the range moved in.
private fun RangeSliderState.syncTo(range: ClosedFloatingPointRange<Float>) {
    if (startValue == range.start && endValue == range.endInclusive) return
    endValue = range.endInclusive
    startValue = range.start
    endValue = range.endInclusive
}
