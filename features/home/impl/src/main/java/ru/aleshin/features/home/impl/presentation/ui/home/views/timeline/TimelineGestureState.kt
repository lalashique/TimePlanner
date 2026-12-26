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

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ru.aleshin.core.utils.extensions.generateUniqueKey
import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.features.home.impl.domain.common.TimelineCollisionBlock
import ru.aleshin.features.home.impl.domain.common.TimelineCollisionResolver
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import ru.aleshin.features.home.impl.presentation.models.TimelineTaskUpdateRequestUi
import ru.aleshin.features.home.impl.presentation.models.TimelineTimeTaskUi
import java.util.Date
import kotlin.math.roundToLong

/**
 * @author Stanislav Aleshin on 17.07.2026.
 */
@Stable
internal class TimelineGestureState {

    var selectedTimeTaskId by mutableStateOf<Long?>(null)
        private set

    var taskEdit by mutableStateOf<TimelineTaskEdit?>(null)
        private set

    var lastDragMode by mutableStateOf<TimelineTaskDragMode?>(null)
        private set

    private var selectedTimeRange by mutableStateOf<TimeRange?>(null)
    private var pendingUpdate by mutableStateOf<TimelineTaskUpdateRequestUi?>(null)
    private var dragOffset = 0f
    private var nextEditSessionId = 0L

    fun startEditMode(
        timeTask: TimelineTimeTaskUi,
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ) {
        if (selectedTimeTaskId != timeTask.timeTask.key) {
            selectedTimeTaskId = timeTask.timeTask.key
            selectedTimeRange = (externalPendingUpdate ?: pendingUpdate)
                ?.takeIf { request -> request.timeTaskId == timeTask.timeTask.key }
                ?.timeRange
                ?: timeTask.timeTask.timeRanges
            lastDragMode = null
        }
    }

    fun synchronize(
        timeTask: TimelineTimeTaskUi,
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ) {
        val actualTimeRange = timeTask.timeTask.timeRanges
        val currentPendingUpdate = pendingUpdate
        if (
            currentPendingUpdate?.timeTaskId == timeTask.timeTask.key &&
            currentPendingUpdate.timeRange == actualTimeRange
        ) {
            pendingUpdate = null
        }
        if (selectedTimeTaskId != timeTask.timeTask.key || taskEdit != null) return

        selectedTimeRange = (externalPendingUpdate ?: pendingUpdate)
            ?.takeIf { request -> request.timeTaskId == timeTask.timeTask.key }
            ?.timeRange
            ?: actualTimeRange
    }

    fun startTaskEdit(
        timeTask: TimelineTimeTaskUi,
        mode: TimelineTaskDragMode,
        collisionMode: TimelineCollisionMode = TimelineCollisionMode.PUSH_EVENTS,
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ): Boolean {
        val canStart = when (mode) {
            TimelineTaskDragMode.MOVE -> timeTask.canMove
            TimelineTaskDragMode.RESIZE_START -> timeTask.canResizeStart
            TimelineTaskDragMode.RESIZE_END -> timeTask.canResizeEnd
        }
        if (
            !canStart ||
            externalPendingUpdate != null ||
            pendingUpdate != null ||
            selectedTimeTaskId != timeTask.timeTask.key
        ) {
            return false
        }

        val timeRange = fetchTimeRange(timeTask)
        nextEditSessionId += 1L
        dragOffset = 0f
        taskEdit = TimelineTaskEdit(
            sessionId = nextEditSessionId,
            timeTaskId = timeTask.timeTask.key,
            mode = mode,
            previousDragMode = lastDragMode,
            originalTimeRange = timeRange,
            currentTimeRange = timeRange,
            collisionMode = collisionMode,
        )
        lastDragMode = mode
        return true
    }

    fun dragTask(
        dragAmount: Float,
        timeTask: TimelineTimeTaskUi,
        scale: TimelineScale,
        timeTasks: List<TimelineTimeTaskUi>,
        timeStep: Long,
        minimumTaskDuration: Long,
    ): Boolean {
        val edit = taskEdit?.takeIf { taskEdit ->
            taskEdit.timeTaskId == timeTask.timeTask.key
        } ?: return false
        val originalOffset = scale.fetchOffset(edit.fetchEditedTime(edit.originalTimeRange))
        val editedOffset = (originalOffset + dragOffset + dragAmount).coerceIn(
            scale.fetchOffset(scale.dayTimeRange.from),
            scale.fetchOffset(scale.dayTimeRange.to),
        )
        val desiredTime = scale.fetchTime(editedOffset).snap(scale.dayTimeRange.from, timeStep)
        val desiredTimeRange = edit.fetchDesiredTimeRange(desiredTime)
        val result = TimelineCollisionResolver(
            dayTimeRange = scale.dayTimeRange,
            timeStep = timeStep,
            minimumTaskDuration = minimumTaskDuration,
        ).resolve(
            originalTimeRange = edit.originalTimeRange,
            desiredTimeRange = desiredTimeRange,
            otherBlocks = timeTasks.mapNotNull { otherTimeTask ->
                otherTimeTask.takeIf { it.timeTask.key != edit.timeTaskId }?.mapToCollisionBlock()
            },
            mode = edit.collisionMode,
        )
        dragOffset = if (result.timeRange == desiredTimeRange) {
            editedOffset - originalOffset
        } else {
            scale.fetchOffset(edit.fetchEditedTime(result.timeRange)) - originalOffset
        }
        val isTimeChanged = result.timeRange != edit.currentTimeRange
        if (isTimeChanged) {
            taskEdit = edit.copy(
                currentTimeRange = result.timeRange,
                affectedTimeRanges = result.affectedTimeRanges,
            )
        }
        return isTimeChanged
    }

    fun finishTaskEdit(): TimelineTaskUpdateRequestUi? {
        val edit = taskEdit ?: return null
        taskEdit = null
        dragOffset = 0f
        if (edit.currentTimeRange == edit.originalTimeRange) {
            selectedTimeRange = edit.originalTimeRange
            lastDragMode = edit.previousDragMode
            return null
        }
        selectedTimeRange = edit.currentTimeRange
        return TimelineTaskUpdateRequestUi(
            operationId = generateUniqueKey(),
            timeTaskId = edit.timeTaskId,
            timeRange = edit.currentTimeRange,
            affectedTimeRanges = edit.affectedTimeRanges,
            isOverlapAllowed = edit.collisionMode == TimelineCollisionMode.OVERLAP,
        ).also { request ->
            pendingUpdate = request
        }
    }

    fun cancelTaskDrag() {
        taskEdit?.let { edit ->
            selectedTimeRange = edit.originalTimeRange
            lastDragMode = edit.previousDragMode
        }
        taskEdit = null
        dragOffset = 0f
    }

    fun exitEditMode() {
        selectedTimeTaskId = null
        selectedTimeRange = null
        lastDragMode = null
        taskEdit = null
        dragOffset = 0f
    }

    fun rejectTimeTaskUpdate(
        request: TimelineTaskUpdateRequestUi,
        timeTask: TimelineTimeTaskUi?,
    ) {
        val currentPendingUpdate = pendingUpdate
        if (
            currentPendingUpdate != null &&
            currentPendingUpdate.operationId != request.operationId
        ) {
            return
        }
        if (
            currentPendingUpdate == null &&
            selectedTimeTaskId == request.timeTaskId &&
            selectedTimeRange != request.timeRange
        ) {
            return
        }

        pendingUpdate = null
        if (selectedTimeTaskId == request.timeTaskId && taskEdit == null) {
            selectedTimeRange = timeTask?.timeTask?.timeRanges
            lastDragMode = null
        }
    }

    fun isTimeTaskUpdatePending(
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ): Boolean {
        return externalPendingUpdate != null || pendingUpdate != null
    }

    fun fetchAffectedTimeRanges(
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ): Map<Long, TimeRange> {
        return taskEdit?.affectedTimeRanges
            ?: (externalPendingUpdate ?: pendingUpdate)?.affectedTimeRanges
            ?: emptyMap()
    }

    fun fetchTimeRange(
        timeTask: TimelineTimeTaskUi,
        externalPendingUpdate: TimelineTaskUpdateRequestUi? = null,
    ): TimeRange {
        return taskEdit
            ?.takeIf { edit -> edit.timeTaskId == timeTask.timeTask.key }
            ?.currentTimeRange
            ?: fetchAffectedTimeRanges(externalPendingUpdate)[timeTask.timeTask.key]
            ?: (externalPendingUpdate ?: pendingUpdate)
                ?.takeIf { request -> request.timeTaskId == timeTask.timeTask.key }
                ?.timeRange
            ?: selectedTimeRange?.takeIf {
                selectedTimeTaskId == timeTask.timeTask.key
            }
            ?: timeTask.timeTask.timeRanges
    }

    private fun TimelineTaskEdit.fetchEditedTime(timeRange: TimeRange): Date = when (mode) {
        TimelineTaskDragMode.MOVE, TimelineTaskDragMode.RESIZE_START -> timeRange.from
        TimelineTaskDragMode.RESIZE_END -> timeRange.to
    }

    private fun TimelineTaskEdit.fetchDesiredTimeRange(time: Date): TimeRange = when (mode) {
        TimelineTaskDragMode.MOVE -> {
            val duration = originalTimeRange.to.time - originalTimeRange.from.time
            TimeRange(from = time, to = Date(time.time + duration))
        }
        TimelineTaskDragMode.RESIZE_START -> originalTimeRange.copy(from = time)
        TimelineTaskDragMode.RESIZE_END -> originalTimeRange.copy(to = time)
    }

    private fun TimelineTimeTaskUi.mapToCollisionBlock() = TimelineCollisionBlock(
        id = timeTask.key,
        timeRange = timeTask.timeRanges,
        canMove = canMove,
        canResizeStart = canResizeStart,
        canResizeEnd = canResizeEnd,
    )

    private fun Date.snap(
        startTime: Date,
        timeStep: Long,
    ): Date {
        val steps = ((time - startTime.time) / timeStep.toDouble()).roundToLong()
        return Date(startTime.time + steps * timeStep)
    }
}
