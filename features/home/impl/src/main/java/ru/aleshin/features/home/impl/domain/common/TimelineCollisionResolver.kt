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

import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import java.util.Date
import kotlin.math.abs

internal data class TimelineCollisionBlock(
    val id: Long,
    val timeRange: TimeRange,
    val canMove: Boolean,
    val canResizeStart: Boolean,
    val canResizeEnd: Boolean,
)

internal data class TimelineCollisionResult(
    val timeRange: TimeRange,
    val affectedTimeRanges: Map<Long, TimeRange>,
)

/**
 * Finds the closest allowed position for an edited task and the resulting time of its neighbours.
 *
 * Tasks that already overlapped each other before the edit are not treated as a collision.
 */
internal class TimelineCollisionResolver(
    private val dayTimeRange: TimeRange,
    private val timeStep: Long,
    private val minimumTaskDuration: Long,
) {

    fun resolve(
        originalTimeRange: TimeRange,
        desiredTimeRange: TimeRange,
        otherBlocks: List<TimelineCollisionBlock>,
        mode: TimelineCollisionMode,
    ): TimelineCollisionResult {
        val startShift = desiredTimeRange.from.time - originalTimeRange.from.time
        val endShift = desiredTimeRange.to.time - originalTimeRange.to.time
        var shift = if (startShift != 0L) startShift else endShift

        while (shift != 0L) {
            val timeRange = TimeRange(
                from = Date(originalTimeRange.from.time + if (startShift != 0L) shift else 0L),
                to = Date(originalTimeRange.to.time + if (endShift != 0L) shift else 0L),
            )
            if (isAllowed(timeRange, startShift != 0L, endShift != 0L)) {
                val affectedTimeRanges = when {
                    shift > 0L && endShift != 0L -> resolveLater(
                        originalTimeRange, timeRange, otherBlocks, mode,
                    )
                    shift < 0L && startShift != 0L -> resolveEarlier(
                        originalTimeRange, timeRange, otherBlocks, mode,
                    )
                    else -> emptyMap()
                }
                if (affectedTimeRanges != null) {
                    return TimelineCollisionResult(timeRange, affectedTimeRanges)
                }
            }
            shift = if (abs(shift) <= timeStep) 0L else shift - timeStep * shift.compareTo(0L)
        }
        return TimelineCollisionResult(originalTimeRange, emptyMap())
    }

    private fun isAllowed(
        timeRange: TimeRange,
        isStartChanged: Boolean,
        isEndChanged: Boolean,
    ): Boolean {
        val isInsideDay = (!isStartChanged || timeRange.from >= dayTimeRange.from) &&
            (!isEndChanged || timeRange.to <= dayTimeRange.to)
        val isMove = isStartChanged && isEndChanged
        return isInsideDay && (isMove || timeRange.visibleDuration() >= minimumTaskDuration)
    }

    private fun resolveLater(
        original: TimeRange,
        updated: TimeRange,
        otherBlocks: List<TimelineCollisionBlock>,
        mode: TimelineCollisionMode,
    ): Map<Long, TimeRange>? {
        val blocks = otherBlocks
            .filter { block -> block.timeRange.from >= original.from }
            .sortedBy { block -> block.timeRange.from }

        return when (mode) {
            TimelineCollisionMode.OVERLAP -> emptyMap()
            TimelineCollisionMode.PUSH_ALL -> pushAll(
                original, updated, blocks, updated.to.time - original.to.time,
            )
            TimelineCollisionMode.PUSH_EVENTS -> pushEvents(original, updated, blocks) { moved, block ->
                (moved.to.time - block.from.time).coerceAtLeast(0L)
            }
            TimelineCollisionMode.RESIZE_NEXT -> resizeNeighbours(
                original, updated, blocks, TimelineCollisionBlock::canResizeStart,
            ) { timeRange -> timeRange.copy(from = updated.to) }
        }
    }

    private fun resolveEarlier(
        original: TimeRange,
        updated: TimeRange,
        otherBlocks: List<TimelineCollisionBlock>,
        mode: TimelineCollisionMode,
    ): Map<Long, TimeRange>? {
        val blocks = otherBlocks
            .filter { block -> block.timeRange.to <= original.to }
            .sortedByDescending { block -> block.timeRange.to }

        return when (mode) {
            TimelineCollisionMode.OVERLAP -> emptyMap()
            TimelineCollisionMode.PUSH_ALL -> pushAll(
                original, updated, blocks, updated.from.time - original.from.time,
            )
            TimelineCollisionMode.PUSH_EVENTS -> pushEvents(original, updated, blocks) { moved, block ->
                (moved.from.time - block.to.time).coerceAtMost(0L)
            }
            TimelineCollisionMode.RESIZE_NEXT -> resizeNeighbours(
                original, updated, blocks, TimelineCollisionBlock::canResizeEnd,
            ) { timeRange -> timeRange.copy(to = updated.from) }
        }
    }

    private fun pushAll(
        original: TimeRange,
        updated: TimeRange,
        blocks: List<TimelineCollisionBlock>,
        shift: Long,
    ): Map<Long, TimeRange>? {
        val (movableBlocks, fixedBlocks) = blocks.partition { block -> block.canMove }
        val movedRanges = movableBlocks.map { block ->
            block.timeRange to block.timeRange.shift(shift)
        } + (original to updated)
        val isBlocked = movedRanges.any { (previous, moved) ->
            fixedBlocks.any { block ->
                !previous.overlaps(block.timeRange) && moved.overlaps(block.timeRange)
            }
        }
        val result = movableBlocks.associate { block -> block.id to block.timeRange.shift(shift) }

        return result.takeIf { !isBlocked && result.values.all(::isInsideDay) }
    }

    private fun pushEvents(
        original: TimeRange,
        updated: TimeRange,
        blocks: List<TimelineCollisionBlock>,
        fetchShift: (moved: TimeRange, block: TimeRange) -> Long,
    ): Map<Long, TimeRange>? {
        val movedRanges = mutableListOf(original to updated)
        val result = mutableMapOf<Long, TimeRange>()

        blocks.forEach { block ->
            val shift = movedRanges
                .filter { (previous, _) -> !previous.overlaps(block.timeRange) }
                .map { (_, moved) -> fetchShift(moved, block.timeRange) }
                .maxByOrNull { value -> abs(value) } ?: 0L
            if (shift != 0L) {
                val movedRange = block.timeRange.shift(shift)
                if (!block.canMove || !isInsideDay(movedRange)) return null
                movedRanges.add(block.timeRange to movedRange)
                result[block.id] = movedRange
            }
        }
        return result
    }

    private fun resizeNeighbours(
        original: TimeRange,
        updated: TimeRange,
        blocks: List<TimelineCollisionBlock>,
        canResize: (TimelineCollisionBlock) -> Boolean,
        resize: (TimeRange) -> TimeRange,
    ): Map<Long, TimeRange>? {
        val collidedBlocks = blocks.filter { block ->
            !original.overlaps(block.timeRange) && updated.overlaps(block.timeRange)
        }
        return collidedBlocks.associate { block ->
            val timeRange = resize(block.timeRange)
            if (!canResize(block) || timeRange.visibleDuration() < minimumTaskDuration) return null
            block.id to timeRange
        }
    }

    private fun isInsideDay(timeRange: TimeRange): Boolean {
        return timeRange.from >= dayTimeRange.from && timeRange.to <= dayTimeRange.to
    }

    private fun TimeRange.visibleDuration(): Long {
        return minOf(to.time, dayTimeRange.to.time) - maxOf(from.time, dayTimeRange.from.time)
    }

    private fun TimeRange.shift(value: Long) = TimeRange(Date(from.time + value), Date(to.time + value))

    private fun TimeRange.overlaps(other: TimeRange) = from < other.to && to > other.from
}
