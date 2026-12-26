/*
 * Copyright 2026 lalashique
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ru.aleshin.features.home.impl.presentation.ui.home.views.timeline

import ru.aleshin.core.utils.functional.TimeRange
import java.util.Date
import kotlin.math.roundToLong

/**
 * Calculates the time of a new task that is drawn on a free part of the timeline.
 */
internal object TimelineCreateRange {

    fun fetchByTap(
        time: Date,
        dayTimeRange: TimeRange,
        freeTimeRanges: List<TimeRange>,
        timeStep: Long,
        minimumDuration: Long,
        defaultDuration: Long,
    ): TimeRange? {
        val desiredTime = time.snap(dayTimeRange.from, timeStep)
        val freeTimeRange = freeTimeRanges.find { timeRange ->
            desiredTime >= timeRange.from && desiredTime < timeRange.to
        } ?: return null
        val latestStartTime = freeTimeRange.to.time - minimumDuration
        if (latestStartTime < freeTimeRange.from.time) return null

        val startTime = desiredTime.time.coerceIn(freeTimeRange.from.time, latestStartTime)
        val endTime = (startTime + defaultDuration).coerceAtMost(freeTimeRange.to.time)
        return TimeRange(Date(startTime), Date(endTime))
    }

    fun fetchByDrag(
        anchorTime: Date,
        time: Date,
        dayTimeRange: TimeRange,
        freeTimeRanges: List<TimeRange>,
        timeStep: Long,
        minimumDuration: Long,
    ): TimeRange? {
        val freeTimeRange = freeTimeRanges.find { timeRange ->
            anchorTime >= timeRange.from && anchorTime < timeRange.to
        } ?: return null
        val start = freeTimeRange.from.time
        val end = freeTimeRange.to.time
        if (end - start < minimumDuration) return null

        val desiredTime = time.snap(dayTimeRange.from, timeStep).time.coerceIn(start, end)
        return if (desiredTime >= anchorTime.time) {
            val endTime = maxOf(desiredTime, anchorTime.time + minimumDuration).coerceAtMost(end)
            TimeRange(Date(minOf(anchorTime.time, endTime - minimumDuration)), Date(endTime))
        } else {
            val startTime = minOf(desiredTime, anchorTime.time - minimumDuration).coerceAtLeast(start)
            TimeRange(Date(startTime), Date(maxOf(anchorTime.time, startTime + minimumDuration)))
        }
    }

    private fun Date.snap(startTime: Date, timeStep: Long): Date {
        val steps = ((time - startTime.time) / timeStep.toDouble()).roundToLong()
        return Date(startTime.time + steps * timeStep)
    }
}
