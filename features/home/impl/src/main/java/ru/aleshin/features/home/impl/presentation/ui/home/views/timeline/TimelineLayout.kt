/*
 * Copyright 2026 Stanislav Aleshin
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

import ru.aleshin.core.utils.functional.Constants
import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.features.home.impl.presentation.models.TimelineTimeTaskUi
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * @author Stanislav Aleshin on 17.07.2026.
 */
internal object TimelineLayout {

    fun calculate(
        dayTimeRange: TimeRange,
        timeTasks: List<TimelineTimeTaskUi>,
        hourHeight: Float,
        minimumTaskHeight: Float,
        maximumTaskHeight: Float,
        longTaskThreshold: Long,
        longTaskScale: Float,
        minimumFreeTimeHeight: Float,
        freeTimeScale: Float,
        taskSpace: Float,
        verticalPadding: Float,
    ): TimelineLayoutResult {
        val scaleSegments = mutableListOf<TimelineScaleSegment>()
        val taskPositions = mutableListOf<TimelineTaskPosition>()
        var currentTime = dayTimeRange.from.time
        var currentOffset = verticalPadding

        fetchOverlapGroups(timeTasks).forEach { group ->
            val groupStart = max(currentTime, group.minOf { it.visibleTimeRange.from.time })
            val groupEnd = group.maxOf { it.visibleTimeRange.to.time }
            if (groupStart > currentTime) {
                currentOffset = addScaleSegment(
                    segments = scaleSegments,
                    timeRange = TimeRange(Date(currentTime), Date(groupStart)),
                    currentOffset = currentOffset,
                    height = calculateFreeTimeHeight(
                        duration = groupStart - currentTime,
                        hourHeight = hourHeight,
                        minimumHeight = minimumFreeTimeHeight,
                        scale = freeTimeScale,
                    ),
                )
            }
            if (groupEnd <= groupStart) return@forEach

            if (group.size == 1) {
                currentOffset = addScaleSegment(
                    segments = scaleSegments,
                    timeRange = TimeRange(Date(groupStart), Date(groupEnd)),
                    currentOffset = currentOffset,
                    height = calculateTaskHeight(
                        duration = groupEnd - groupStart,
                        hourHeight = hourHeight,
                        minimumHeight = minimumTaskHeight,
                        maximumHeight = maximumTaskHeight,
                        longTaskThreshold = longTaskThreshold,
                        longTaskScale = longTaskScale,
                    ),
                )
            } else {
                calculateOverlapGroupHeights(group, hourHeight, minimumTaskHeight).forEach { (timeRange, height) ->
                    currentOffset = addScaleSegment(
                        segments = scaleSegments,
                        timeRange = timeRange,
                        currentOffset = currentOffset,
                        height = height,
                    )
                }
            }
            group.forEach { timeTask ->
                val top = scaleSegments.first { segment ->
                    segment.timeRange.from.time == max(groupStart, timeTask.visibleTimeRange.from.time)
                }.top
                val bottom = scaleSegments.last { segment ->
                    segment.timeRange.to == timeTask.visibleTimeRange.to
                }.bottom
                taskPositions.add(
                    TimelineTaskPosition(
                        timeTaskId = timeTask.timeTask.key,
                        top = top + taskSpace / 2f,
                        height = (bottom - top - taskSpace).coerceAtLeast(0f),
                    ),
                )
            }
            currentTime = groupEnd
        }
        if (currentTime < dayTimeRange.to.time) {
            currentOffset = addScaleSegment(
                segments = scaleSegments,
                timeRange = TimeRange(Date(currentTime), dayTimeRange.to),
                currentOffset = currentOffset,
                height = calculateFreeTimeHeight(
                    duration = dayTimeRange.to.time - currentTime,
                    hourHeight = hourHeight,
                    minimumHeight = minimumFreeTimeHeight,
                    scale = freeTimeScale,
                ),
            )
        }
        val timelineHeight = currentOffset + verticalPadding

        return TimelineLayoutResult(
            scale = TimelineScale(
                dayTimeRange = dayTimeRange,
                height = timelineHeight,
                segments = scaleSegments,
            ),
            taskPositions = taskPositions,
        )
    }

    /** Splits overlapping time ranges into side by side lanes. */
    fun calculateLanes(timeRanges: List<TimeRange>): List<TimelineTaskLane> {
        val result = MutableList(timeRanges.size) { TimelineTaskLane(index = 0, count = 1) }
        val group = mutableMapOf<Int, Int>()
        val laneEnds = mutableListOf<Date>()

        fun closeGroup() {
            group.forEach { (rangeIndex, laneIndex) ->
                result[rangeIndex] = TimelineTaskLane(index = laneIndex, count = laneEnds.size)
            }
            group.clear()
            laneEnds.clear()
        }

        timeRanges.withIndex().sortedBy { (_, timeRange) -> timeRange.from }.forEach { (index, timeRange) ->
            if (laneEnds.isNotEmpty() && laneEnds.all { laneEnd -> laneEnd <= timeRange.from }) closeGroup()
            val freeLane = laneEnds.indexOfFirst { laneEnd -> laneEnd <= timeRange.from }
            if (freeLane >= 0) {
                laneEnds[freeLane] = timeRange.to
                group[index] = freeLane
            } else {
                laneEnds.add(timeRange.to)
                group[index] = laneEnds.lastIndex
            }
        }
        closeGroup()
        return result
    }

    /**
     * Keeps cards from covering each other while a dragged card pushes its neighbours,
     * because short tasks are drawn taller than their time on the scale.
     */
    fun stackTaskPositions(
        positions: List<TimelineTaskPosition>,
        timeRanges: List<TimeRange>,
        lanes: List<TimelineTaskLane>,
        draggedIndex: Int,
        taskSpace: Float,
    ): List<TimelineTaskPosition> {
        val result = positions.toMutableList()
        val dragged = positions[draggedIndex]
        val draggedRange = timeRanges[draggedIndex]
        val indexes = positions.indices.filter { index ->
            index != draggedIndex && lanes[index].count == 1
        }

        var nextTop = dragged.top + dragged.height + taskSpace
        indexes.filter { index -> timeRanges[index].from >= draggedRange.to }
            .sortedBy { index -> timeRanges[index].from }
            .forEach { index ->
                result[index] = result[index].copy(top = max(result[index].top, nextTop))
                nextTop = result[index].top + result[index].height + taskSpace
            }
        var nextBottom = dragged.top - taskSpace
        indexes.filter { index -> timeRanges[index].to <= draggedRange.from }
            .sortedByDescending { index -> timeRanges[index].to }
            .forEach { index ->
                val position = result[index]
                result[index] = position.copy(
                    top = min(position.top, nextBottom - position.height).coerceAtLeast(0f),
                )
                nextBottom = result[index].top - taskSpace
            }
        return result
    }

    fun fetchVisibleHourTimes(
        hourTimes: List<Date>,
        boundaryOffsets: List<Float>,
        scale: TimelineScale,
        minimumDistance: Float,
    ): List<Date> {
        val visibleOffsets = mutableListOf<Float>()

        return hourTimes.filter { hourTime ->
            val hourOffset = scale.fetchOffset(hourTime)
            val hasBoundarySpace = boundaryOffsets.all { boundaryOffset ->
                abs(hourOffset - boundaryOffset) >= minimumDistance
            }
            val hasLabelSpace = visibleOffsets.all { visibleOffset ->
                abs(hourOffset - visibleOffset) >= minimumDistance
            }
            (hasBoundarySpace && hasLabelSpace).also { isVisible ->
                if (isVisible) visibleOffsets.add(hourOffset)
            }
        }
    }

    fun calculateLabelTopPositions(
        anchorOffsets: List<Float>,
        labelHeights: List<Float>,
        minimumGap: Float,
        minimumTop: Float,
        maximumBottom: Float,
    ): List<Float> {
        require(anchorOffsets.size == labelHeights.size)
        if (anchorOffsets.isEmpty()) return emptyList()

        val availableHeight = (maximumBottom - minimumTop).coerceAtLeast(0f)
        val totalLabelHeight = labelHeights.sumOf { height ->
            height.coerceAtLeast(0f).toDouble()
        }.toFloat()
        val effectiveGap = if (anchorOffsets.size > 1) {
            min(
                minimumGap.coerceAtLeast(0f),
                ((availableHeight - totalLabelHeight) / (anchorOffsets.size - 1)).coerceAtLeast(0f),
            )
        } else {
            0f
        }
        val sortedIndexes = anchorOffsets.indices.sortedWith(
            compareBy<Int> { index -> anchorOffsets[index] }.thenBy { index -> index },
        )
        val result = MutableList(anchorOffsets.size) { minimumTop }
        var nextTop = minimumTop

        sortedIndexes.forEach { index ->
            val height = labelHeights[index].coerceAtLeast(0f)
            val maximumTop = (maximumBottom - height).coerceAtLeast(minimumTop)
            val preferredTop = (anchorOffsets[index] - height / 2f).coerceIn(
                minimumTop,
                maximumTop,
            )
            val top = max(preferredTop, nextTop)
            result[index] = top
            nextTop = top + height + effectiveGap
        }

        val lastIndex = sortedIndexes.last()
        if (result[lastIndex] + labelHeights[lastIndex] > maximumBottom) {
            var nextBottom = maximumBottom
            sortedIndexes.asReversed().forEach { index ->
                val height = labelHeights[index].coerceAtLeast(0f)
                val top = min(result[index], nextBottom - height)
                result[index] = top
                nextBottom = top - effectiveGap
            }
        }
        if (result[sortedIndexes.first()] < minimumTop) {
            var packedTop = minimumTop
            sortedIndexes.forEach { index ->
                result[index] = max(result[index], packedTop)
                packedTop = result[index] +
                    labelHeights[index].coerceAtLeast(0f) +
                    effectiveGap
            }
        }
        return result
    }

    fun calculateEditedTaskPosition(
        basePosition: TimelineTaskPosition,
        timeRange: TimeRange,
        scale: TimelineScale,
        minimumTaskHeight: Float,
        dragMode: TimelineTaskDragMode?,
        taskSpace: Float,
        fixedMoveHeight: Float? = null,
    ): TimelineTaskPosition {
        val startOffset = scale.fetchOffset(timeRange.from)
        val endOffset = scale.fetchOffset(timeRange.to)
        val halfTaskSpace = taskSpace / 2f
        val minimumCardHeight = (minimumTaskHeight - taskSpace).coerceAtLeast(0f)
        val timeRangeHeight = (endOffset - startOffset - taskSpace).coerceAtLeast(0f)
        val readableHeight = timeRangeHeight.coerceAtLeast(minimumCardHeight)

        return when (dragMode) {
            TimelineTaskDragMode.MOVE -> basePosition.copy(
                top = startOffset + halfTaskSpace,
                height = fixedMoveHeight ?: basePosition.height,
            )
            TimelineTaskDragMode.RESIZE_START -> basePosition.copy(
                top = startOffset + halfTaskSpace,
                height = readableHeight,
            )
            TimelineTaskDragMode.RESIZE_END -> {
                val availableHeight = (endOffset - halfTaskSpace).coerceAtLeast(0f)
                val height = readableHeight.coerceAtMost(availableHeight)
                basePosition.copy(
                    top = endOffset - halfTaskSpace - height,
                    height = height,
                )
            }
            null -> basePosition.copy(
                top = startOffset + halfTaskSpace,
                height = readableHeight,
            )
        }
    }

    private fun fetchOverlapGroups(timeTasks: List<TimelineTimeTaskUi>): List<List<TimelineTimeTaskUi>> {
        val groups = mutableListOf<MutableList<TimelineTimeTaskUi>>()
        var groupEnd: Date? = null

        timeTasks.sortedBy { timeTask -> timeTask.visibleTimeRange.from }.forEach { timeTask ->
            val timeRange = timeTask.visibleTimeRange
            val currentEnd = groupEnd
            if (currentEnd != null && timeRange.from < currentEnd) {
                groups.last().add(timeTask)
                groupEnd = maxOf(currentEnd, timeRange.to)
            } else {
                groups.add(mutableListOf(timeTask))
                groupEnd = timeRange.to
            }
        }
        return groups
    }

    private fun calculateOverlapGroupHeights(
        group: List<TimelineTimeTaskUi>,
        hourHeight: Float,
        minimumTaskHeight: Float,
    ): List<Pair<TimeRange, Float>> {
        val timeRanges = group.flatMap { timeTask ->
            listOf(timeTask.visibleTimeRange.from, timeTask.visibleTimeRange.to)
        }.distinct().sorted().zipWithNext { from, to -> TimeRange(from, to) }
        val heights = timeRanges.map { timeRange ->
            (timeRange.to.time - timeRange.from.time).toFloat() / Constants.Date.MILLIS_IN_HOUR * hourHeight
        }.toMutableList()

        group.forEach { timeTask ->
            val indexes = timeRanges.indices.filter { index ->
                timeRanges[index].from >= timeTask.visibleTimeRange.from &&
                    timeRanges[index].to <= timeTask.visibleTimeRange.to
            }
            val height = indexes.sumOf { index -> heights[index].toDouble() }.toFloat()
            if (height > 0f && height < minimumTaskHeight) {
                indexes.forEach { index -> heights[index] *= minimumTaskHeight / height }
            }
        }
        return timeRanges.zip(heights)
    }

    private fun addScaleSegment(
        segments: MutableList<TimelineScaleSegment>,
        timeRange: TimeRange,
        currentOffset: Float,
        height: Float,
    ): Float {
        segments.add(
            TimelineScaleSegment(
                timeRange = timeRange,
                top = currentOffset,
                bottom = currentOffset + height,
            ),
        )
        return currentOffset + height
    }

    private fun calculateTaskHeight(
        duration: Long,
        hourHeight: Float,
        minimumHeight: Float,
        maximumHeight: Float,
        longTaskThreshold: Long,
        longTaskScale: Float,
    ): Float {
        val proportionalHeight = if (duration <= longTaskThreshold) {
            duration.toFloat() / Constants.Date.MILLIS_IN_HOUR * hourHeight
        } else {
            val thresholdHeight = longTaskThreshold.toFloat() /
                Constants.Date.MILLIS_IN_HOUR * hourHeight
            val compressedDuration = duration - longTaskThreshold
            thresholdHeight + compressedDuration.toFloat() /
                Constants.Date.MILLIS_IN_HOUR * hourHeight * longTaskScale
        }
        return proportionalHeight.coerceIn(minimumHeight, maximumHeight)
    }

    private fun calculateFreeTimeHeight(
        duration: Long,
        hourHeight: Float,
        minimumHeight: Float,
        scale: Float,
    ): Float {
        val proportionalHeight = duration.toFloat() / Constants.Date.MILLIS_IN_HOUR * hourHeight * scale
        return proportionalHeight.coerceAtLeast(minimumHeight)
    }
}
