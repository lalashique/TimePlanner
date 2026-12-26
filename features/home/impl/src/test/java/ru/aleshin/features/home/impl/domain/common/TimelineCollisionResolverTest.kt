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
package ru.aleshin.features.home.impl.domain.common

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.aleshin.core.utils.functional.Constants
import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode.OVERLAP
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode.PUSH_ALL
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode.PUSH_EVENTS
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode.RESIZE_NEXT
import java.util.Date
import kotlin.random.Random

internal class TimelineCollisionResolverTest {

    private val resolver = TimelineCollisionResolver(range(0, 1440), STEP, STEP)

    // Dragged 9-10. Others: 7-8, 10:30-11, 11-12, 15-16.
    private val others = listOf(
        block(1, 420, 480),
        block(2, 630, 660),
        block(3, 660, 720),
        block(4, 900, 960),
    )

    @Test
    fun pushEventsLaterUsesGapsFirst() {
        check(PUSH_EVENTS, 570, 630, others, 570, 630)
        check(PUSH_EVENTS, 600, 660, others, 600, 660, 2 to (660 to 690), 3 to (690 to 750))
    }

    @Test
    fun pushEventsEarlier() {
        check(PUSH_EVENTS, 450, 510, others, 450, 510, 1 to (390 to 450))
    }

    @Test
    fun pushAllKeepsGaps() {
        check(
            PUSH_ALL, 550, 610, others, 550, 610,
            2 to (640 to 670), 3 to (670 to 730), 4 to (910 to 970),
        )
        check(PUSH_ALL, 530, 590, others, 530, 590, 1 to (410 to 470))
    }

    @Test
    fun resizeNextShortensNeighbourAndStopsAtMinimum() {
        check(RESIZE_NEXT, 580, 640, others, 580, 640, 2 to (640 to 660))
        check(RESIZE_NEXT, 700, 760, others, 595, 655, 2 to (655 to 660))
        check(RESIZE_NEXT, 450, 510, others, 450, 510, 1 to (420 to 450))
    }

    @Test
    fun overlapChangesNothingElse() {
        check(OVERLAP, 640, 700, others, 640, 700)
    }

    @Test
    fun resizingEndPushesAndShorteningDoesNotPull() {
        check(PUSH_EVENTS, 540, 645, others, 540, 645, 2 to (645 to 675), 3 to (675 to 735))
        check(PUSH_ALL, 540, 570, others, 540, 570)
    }

    @Test
    fun pushingStopsAtMidnightAndDayStart() {
        val late = listOf(block(1, 1320, 1380), block(2, 1390, 1430))
        check(PUSH_EVENTS, 1380, 1440, late, 1280, 1340, 1 to (1340 to 1400), 2 to (1400 to 1440))
        check(PUSH_ALL, 1000, 1060, late, 550, 610, 1 to (1330 to 1390), 2 to (1400 to 1440))
        check(PUSH_EVENTS, 0, 60, others, 60, 120, 1 to (0 to 60))
    }

    @Test
    fun overnightTaskIsNotPushed() {
        val overnight = block(1, 1380, 1500, canMove = false, canResizeEnd = false)
        check(PUSH_EVENTS, 1370, 1430, listOf(overnight), 1320, 1380)
        check(PUSH_ALL, 1370, 1430, listOf(overnight), 1320, 1380)
        check(RESIZE_NEXT, 1370, 1430, listOf(overnight), 1370, 1430, 1 to (1430 to 1500))
    }

    @Test
    fun existingOverlapDoesNotBlockDragging() {
        val overlapping = listOf(block(1, 570, 630))
        TimelineCollisionMode.entries.filter { it != PUSH_ALL }.forEach { mode ->
            check(mode, 560, 620, overlapping, 560, 620)
        }
    }

    @Test
    fun randomSchedulesNeverGetNewOverlapsOrLeaveTheDay() {
        val random = Random(7)
        repeat(3000) {
            val points = List(14) { random.nextInt(0, 289) * 5 }.distinct().sorted()
            val ranges = points.chunked(2).filter { it.size == 2 }.map { range(it[0], it[1]) }
            val draggedIndex = random.nextInt(ranges.size)
            val original = ranges[draggedIndex]
            val shift = random.nextInt(-200, 200) * STEP
            val blocks = ranges.mapIndexed { index, timeRange ->
                TimelineCollisionBlock(index.toLong(), timeRange, true, true, true)
            }.filter { it.id != draggedIndex.toLong() }
            val desired = when (random.nextInt(3)) {
                0 -> TimeRange(Date(original.from.time + shift), Date(original.to.time + shift))
                1 -> original.copy(from = Date(original.from.time + shift))
                else -> original.copy(to = Date(original.to.time + shift))
            }
            listOf(PUSH_ALL, PUSH_EVENTS, RESIZE_NEXT).forEach { mode ->
                val result = resolver.resolve(original, desired, blocks, mode)
                val all = (blocks.map { result.affectedTimeRanges[it.id] ?: it.timeRange } + result.timeRange)
                    .sortedBy { it.from }
                assert(all.first().from >= range(0, 1).from && all.last().to <= range(0, 1440).to)
                all.zipWithNext { a, b -> assert(a.to <= b.from) { "$mode $a $b" } }
                all.forEach { assert(it.to.time - it.from.time >= STEP) }
                if (mode != RESIZE_NEXT) {
                    blocks.forEach { block ->
                        val moved = result.affectedTimeRanges[block.id] ?: block.timeRange
                        assertEquals(block.timeRange.to.time - block.timeRange.from.time, moved.to.time - moved.from.time)
                    }
                }
            }
        }
    }

    private fun check(
        mode: TimelineCollisionMode,
        from: Int,
        to: Int,
        blocks: List<TimelineCollisionBlock>,
        expectedFrom: Int,
        expectedTo: Int,
        vararg affected: Pair<Int, Pair<Int, Int>>,
    ) {
        val result = resolver.resolve(range(540, 600), range(from, to), blocks, mode)
        assertEquals(range(expectedFrom, expectedTo), result.timeRange)
        assertEquals(
            affected.associate { (id, time) -> id.toLong() to range(time.first, time.second) },
            result.affectedTimeRanges,
        )
    }

    private fun block(id: Int, from: Int, to: Int, canMove: Boolean = true, canResizeEnd: Boolean = true) =
        TimelineCollisionBlock(id.toLong(), range(from, to), canMove, true, canResizeEnd)

    private fun range(from: Int, to: Int) = TimeRange(
        Date(from * Constants.Date.MILLIS_IN_MINUTE),
        Date(to * Constants.Date.MILLIS_IN_MINUTE),
    )
}

private const val STEP = 5L * Constants.Date.MILLIS_IN_MINUTE
