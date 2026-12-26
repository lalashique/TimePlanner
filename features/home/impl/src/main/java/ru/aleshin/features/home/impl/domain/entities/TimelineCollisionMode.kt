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
package ru.aleshin.features.home.impl.domain.entities

/**
 * Defines what happens to other tasks when a dragged task collides with them.
 */
internal enum class TimelineCollisionMode {
    /** Every following task moves by the same amount, gaps are preserved. */
    PUSH_ALL,

    /** Only tasks that are hit move, gaps are used up first. */
    PUSH_EVENTS,

    /** The neighbour gives up its time and becomes shorter. */
    RESIZE_NEXT,

    /** Nothing else changes, tasks may overlap. */
    OVERLAP;

    fun next(): TimelineCollisionMode = entries[(ordinal + 1) % entries.size]
}
