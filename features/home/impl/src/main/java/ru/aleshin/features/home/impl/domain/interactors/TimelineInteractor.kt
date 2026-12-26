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
package ru.aleshin.features.home.impl.domain.interactors

import kotlinx.coroutines.flow.first
import ru.aleshin.core.domain.common.TimeOverlayException
import ru.aleshin.core.domain.common.TimeOverlayManager
import ru.aleshin.core.domain.entities.schedules.ScheduleDetails
import ru.aleshin.core.domain.entities.tasks.TimeTask
import ru.aleshin.core.domain.entities.tasks.TimeTaskDetails
import ru.aleshin.core.domain.repository.ScheduleRepository
import ru.aleshin.core.domain.repository.TimeTaskRepository
import ru.aleshin.core.utils.extensions.isCurrentDay
import ru.aleshin.core.utils.extensions.shiftDay
import ru.aleshin.core.utils.extensions.shiftHours
import ru.aleshin.core.utils.extensions.startThisDay
import ru.aleshin.core.utils.functional.Constants
import ru.aleshin.core.utils.functional.DomainResult
import ru.aleshin.core.utils.functional.TimeRange
import ru.aleshin.core.utils.functional.TimeShiftException
import ru.aleshin.core.utils.managers.DateManager
import ru.aleshin.features.home.impl.domain.common.HomeEitherWrapper
import ru.aleshin.features.home.impl.domain.entities.HomeFailures
import ru.aleshin.features.home.impl.domain.entities.TimelineSchedule
import ru.aleshin.features.home.impl.domain.entities.TimelineTaskUpdate
import ru.aleshin.features.home.impl.domain.entities.TimelineTimeTask
import java.util.Date
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

/**
 * @author Stanislav Aleshin on 17.07.2026.
 */
internal interface TimelineInteractor {

    fun fetchTimelineSchedule(date: Date, schedule: ScheduleDetails?): TimelineSchedule

    suspend fun updateTimeTasks(
        timeRanges: Map<Long, TimeRange>,
        isOverlapAllowed: Boolean,
    ): DomainResult<HomeFailures, List<TimelineTaskUpdate>>

    suspend fun undoTimeTaskUpdates(
        updates: List<TimelineTaskUpdate>,
    ): DomainResult<HomeFailures, List<TimelineTaskUpdate>>

    class Base @Inject constructor(
        private val scheduleRepository: ScheduleRepository,
        private val timeTaskRepository: TimeTaskRepository,
        private val overlayManager: TimeOverlayManager,
        private val dateManager: DateManager,
        private val eitherWrapper: HomeEitherWrapper,
    ) : TimelineInteractor {

        override fun fetchTimelineSchedule(
            date: Date,
            schedule: ScheduleDetails?,
        ): TimelineSchedule {
            val dayStart = date.startThisDay()
            val dayEnd = dayStart.shiftDay(1)
            val dayTimeRange = TimeRange(dayStart, dayEnd)
            val timeTasks = schedule?.timeTasks.orEmpty()
                .filter { timeTask -> timeTask.startTime < dayEnd && timeTask.endTime > dayStart }
                .sortedBy { timeTask -> timeTask.startTime }
            val visibleTimeTasks = timeTasks.mapNotNull { timeTask ->
                val visibleTimeRange = timeTask.timeRange.intersect(dayTimeRange)
                if (visibleTimeRange != null) timeTask to visibleTimeRange else null
            }
            val visibleTimeRanges = visibleTimeTasks.map { (_, visibleTimeRange) ->
                visibleTimeRange
            }

            return TimelineSchedule(
                date = date,
                dayTimeRange = dayTimeRange,
                initialTime = fetchInitialTime(date, dayTimeRange, timeTasks),
                timeStep = TIME_STEP,
                minimumTaskDuration = MINIMUM_TASK_DURATION,
                timeTasks = visibleTimeTasks.map { (timeTask, visibleTimeRange) ->
                    timeTask.fetchTimelineTimeTask(
                        visibleTimeRange = visibleTimeRange,
                        dayTimeRange = dayTimeRange,
                    )
                },
                freeTimeRanges = visibleTimeRanges.fetchFreeTimeRanges(dayTimeRange),
            )
        }

        override suspend fun updateTimeTasks(
            timeRanges: Map<Long, TimeRange>,
            isOverlapAllowed: Boolean,
        ) = eitherWrapper.wrap {
            val updates = timeRanges.map { (timeTaskId, timeRange) ->
                val previousTimeTask = checkNotNull(timeTaskRepository.fetchTimeTaskById(timeTaskId))
                validateDuration(previousTimeTask.timeRange, timeRange)
                TimelineTaskUpdate(
                    previousTimeTask = previousTimeTask,
                    updatedTimeTask = previousTimeTask.copy(
                        timeRange = timeRange,
                        linkedTemplateId = null,
                    ),
                )
            }
            if (!isOverlapAllowed) validateNewOverlaps(updates)
            timeTaskRepository.addOrUpdateTimeTasks(updates.map { update -> update.updatedTimeTask })
            updates
        }

        override suspend fun undoTimeTaskUpdates(
            updates: List<TimelineTaskUpdate>,
        ) = eitherWrapper.wrap {
            val undoUpdates = updates.map { update ->
                val currentTimeTask = checkNotNull(
                    timeTaskRepository.fetchTimeTaskById(update.updatedTimeTask.key),
                )
                TimelineTaskUpdate(
                    previousTimeTask = currentTimeTask,
                    updatedTimeTask = currentTimeTask.copy(
                        timeRange = update.previousTimeTask.timeRange,
                        linkedTemplateId = update.previousTimeTask.linkedTemplateId,
                    ),
                )
            }
            timeTaskRepository.addOrUpdateTimeTasks(undoUpdates.map { update -> update.updatedTimeTask })
            undoUpdates
        }

        private fun fetchInitialTime(
            date: Date,
            dayTimeRange: TimeRange,
            timeTasks: List<TimeTaskDetails>,
        ): Date {
            val currentTime = dateManager.fetchCurrentDate()
            val initialTime = when {
                date.isCurrentDay(currentTime) -> currentTime
                timeTasks.isNotEmpty() -> timeTasks.first().startTime.shiftHours(-1)
                else -> dayTimeRange.from.shiftHours(DEFAULT_INITIAL_HOUR)
            }
            return Date(initialTime.time.coerceIn(dayTimeRange.from.time, dayTimeRange.to.time))
        }

        private fun TimeTaskDetails.fetchTimelineTimeTask(
            visibleTimeRange: TimeRange,
            dayTimeRange: TimeRange,
        ): TimelineTimeTask {
            return TimelineTimeTask(
                timeTask = TimeTask(
                    key = key,
                    date = date,
                    createdAt = createdAt,
                    timeRange = timeRange,
                    category = mainCategory,
                    subCategory = subCategory,
                    linkedTemplateId = linkedTemplateId,
                    isCompleted = isCompleted,
                    priority = priority,
                    isEnableNotification = isEnableNotification,
                    taskNotifications = taskNotifications,
                    isConsiderInStatistics = isConsiderInStatistics,
                    note = note,
                ),
                executionStatus = executionStatus,
                visibleTimeRange = visibleTimeRange,
                canMove = startTime >= dayTimeRange.from &&
                    endTime <= dayTimeRange.to &&
                    endTime.time - startTime.time <
                    dayTimeRange.to.time - dayTimeRange.from.time,
                canResizeStart = startTime >= dayTimeRange.from,
                canResizeEnd = endTime <= dayTimeRange.to,
            )
        }

        private fun validateDuration(previous: TimeRange, updated: TimeRange) {
            val previousDuration = previous.to.time - previous.from.time
            val updatedDuration = updated.to.time - updated.from.time
            if (updatedDuration < minOf(previousDuration, MINIMUM_TASK_DURATION)) {
                throw TimeShiftException()
            }
        }

        private suspend fun validateNewOverlaps(updates: List<TimelineTaskUpdate>) {
            val scheduleRange = TimeRange(
                from = updates.minOf { update -> update.previousTimeTask.date }.shiftDay(-1),
                to = updates.maxOf { update -> update.previousTimeTask.date }.shiftDay(2),
            )
            val previousTimeRanges = scheduleRepository.fetchSchedulesByRange(scheduleRange).first()
                .flatMap { schedule -> schedule.allTimeTasks }
                .associate { timeTask -> timeTask.key to timeTask.timeRange }
            val updatedTimeRanges = previousTimeRanges + updates.associate { update ->
                update.updatedTimeTask.key to update.updatedTimeTask.timeRange
            }

            updates.forEach { update ->
                val timeTaskId = update.updatedTimeTask.key
                val previousTimeRange = update.previousTimeTask.timeRange
                val otherTimeRanges = updatedTimeRanges.filterKeys { otherId ->
                    val otherPreviousRange = previousTimeRanges[otherId]
                    otherId != timeTaskId && otherPreviousRange != null &&
                        !overlayManager.isOverlay(previousTimeRange, listOf(otherPreviousRange)).isOverlay
                }
                val overlayResult = overlayManager.isOverlay(
                    current = update.updatedTimeTask.timeRange,
                    allTimeRanges = otherTimeRanges.values.toList(),
                )
                if (overlayResult.isOverlay) {
                    throw TimeOverlayException(
                        startOverlay = overlayResult.leftTimeBorder,
                        endOverlay = overlayResult.rightTimeBorder,
                    )
                }
            }
        }

        private fun List<TimeRange>.fetchFreeTimeRanges(
            dayTimeRange: TimeRange,
        ): List<TimeRange> {
            val freeTimeRanges = mutableListOf<TimeRange>()
            var currentTime = dayTimeRange.from.time

            sortedBy { timeRange -> timeRange.from }.forEach { timeRange ->
                val startTime = max(timeRange.from.time, dayTimeRange.from.time)
                val endTime = min(timeRange.to.time, dayTimeRange.to.time)
                if (startTime > currentTime) {
                    freeTimeRanges.add(TimeRange(Date(currentTime), Date(startTime)))
                }
                currentTime = max(currentTime, endTime)
            }
            if (currentTime < dayTimeRange.to.time) {
                freeTimeRanges.add(TimeRange(Date(currentTime), dayTimeRange.to))
            }
            return freeTimeRanges
        }

        private fun TimeRange.intersect(other: TimeRange): TimeRange? {
            val startTime = max(from.time, other.from.time)
            val endTime = min(to.time, other.to.time)
            return if (startTime < endTime) TimeRange(Date(startTime), Date(endTime)) else null
        }
    }
}

private const val DEFAULT_INITIAL_HOUR = 8
private const val TIME_STEP_MINUTES = 5L
private const val TIME_STEP = TIME_STEP_MINUTES * Constants.Date.MILLIS_IN_MINUTE
private const val MINIMUM_TASK_DURATION = TIME_STEP
