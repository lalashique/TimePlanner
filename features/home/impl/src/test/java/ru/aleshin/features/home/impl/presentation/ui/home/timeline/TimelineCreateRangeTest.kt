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
package ru.aleshin.features.home.impl.presentation.ui.home.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.aleshin.core.utils.functional.Constants
import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.features.home.impl.presentation.ui.home.views.timeline.TimelineCreateRange
import ru.aleshin.features.home.impl.presentation.ui.home.views.timeline.TimelineLayout
import ru.aleshin.features.home.impl.presentation.ui.home.views.timeline.TimelineTaskLane
import java.util.Date

internal class TimelineCreateRangeTest {

    private val free = listOf(range(0, 540), range(600, 720))

    @Test
    fun dragSetsLengthInBothDirections() {
        assertEquals(range(610, 660), drag(610, 661))
        assertEquals(range(605, 650), drag(650, 604))
    }

    @Test
    fun dragStopsAtNeighboursAndKeepsMinimumLength() {
        assertEquals(range(650, 720), drag(650, 900))
        assertEquals(range(600, 650), drag(650, 100))
        assertEquals(range(650, 655), drag(650, 650))
        assertNull(drag(560, 580))
    }

    @Test
    fun lanesAreSharedOnlyByOverlappingTasks() {
        val lanes = TimelineLayout.calculateLanes(
            listOf(range(0, 60), range(30, 90), range(60, 120), range(120, 180)),
        )
        assertEquals(
            listOf(TimelineTaskLane(0, 2), TimelineTaskLane(1, 2), TimelineTaskLane(0, 2), TimelineTaskLane(0, 1)),
            lanes,
        )
    }

    private fun drag(anchor: Int, time: Int) = TimelineCreateRange.fetchByDrag(
        anchorTime = range(anchor, anchor).from,
        time = range(time, time).from,
        dayTimeRange = range(0, 1440),
        freeTimeRanges = free,
        timeStep = 5L * Constants.Date.MILLIS_IN_MINUTE,
        minimumDuration = 5L * Constants.Date.MILLIS_IN_MINUTE,
    )

    private fun range(from: Int, to: Int) = TimeRange(
        Date(from * Constants.Date.MILLIS_IN_MINUTE.toLong()),
        Date(to * Constants.Date.MILLIS_IN_MINUTE.toLong()),
    )
}
