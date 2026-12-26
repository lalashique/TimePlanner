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
package ru.aleshin.features.home.impl.presentation.managers

import android.content.Context
import androidx.core.content.edit
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import javax.inject.Inject

/**
 * Remembers the drag mode of the timeline.
 *
 * Kept out of the settings database so its schema and backups stay compatible with the original app.
 */
internal interface TimelineCollisionModeStorage {

    fun fetchMode(): TimelineCollisionMode
    fun saveMode(mode: TimelineCollisionMode)

    class Base @Inject constructor(
        private val applicationContext: Context,
    ) : TimelineCollisionModeStorage {

        private val preferences by lazy {
            applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        }

        override fun fetchMode(): TimelineCollisionMode {
            val modeName = preferences.getString(MODE_KEY, null)
            return TimelineCollisionMode.entries.find { mode -> mode.name == modeName }
                ?: TimelineCollisionMode.PUSH_EVENTS
        }

        override fun saveMode(mode: TimelineCollisionMode) {
            preferences.edit { putString(MODE_KEY, mode.name) }
        }
    }
}

private const val PREFERENCES_NAME = "timeline_preferences"
private const val MODE_KEY = "collision_mode"
