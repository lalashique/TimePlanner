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

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import ru.aleshin.features.home.impl.presentation.theme.HomeThemeRes
import ru.aleshin.features.home.impl.presentation.theme.tokens.HomeIcons
import ru.aleshin.features.home.impl.presentation.theme.tokens.HomeStrings

/**
 * Shows the icon of the current drag mode. A click switches to the next one and names it in a toast.
 */
@Composable
internal fun TimelineCollisionModeButton(
    modifier: Modifier = Modifier,
    mode: TimelineCollisionMode,
    enabled: Boolean,
    onModeChange: (TimelineCollisionMode) -> Unit,
) {
    val context = LocalContext.current
    val strings = HomeThemeRes.strings
    val description = "${strings.collisionModeIconDesc}: ${mode.fetchTitle(strings)}"
    var toast by remember { mutableStateOf<Toast?>(null) }

    Surface(
        modifier = modifier
            .size(48.dp)
            .semantics { contentDescription = description },
        onClick = {
            val nextMode = mode.next()
            onModeChange(nextMode)
            toast?.cancel()
            toast = Toast.makeText(context, nextMode.fetchTitle(strings), Toast.LENGTH_SHORT).apply { show() }
        },
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shadowElevation = 3.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                modifier = Modifier.size(24.dp),
                painter = painterResource(mode.fetchIcon(HomeThemeRes.icons)),
                contentDescription = null,
            )
        }
    }
}

private fun TimelineCollisionMode.fetchTitle(strings: HomeStrings): String = when (this) {
    TimelineCollisionMode.PUSH_ALL -> strings.collisionPushAllTitle
    TimelineCollisionMode.PUSH_EVENTS -> strings.collisionPushEventsTitle
    TimelineCollisionMode.RESIZE_NEXT -> strings.collisionResizeNextTitle
    TimelineCollisionMode.OVERLAP -> strings.collisionOverlapTitle
}

private fun TimelineCollisionMode.fetchIcon(icons: HomeIcons): Int = when (this) {
    TimelineCollisionMode.PUSH_ALL -> icons.collisionPushAll
    TimelineCollisionMode.PUSH_EVENTS -> icons.collisionPushEvents
    TimelineCollisionMode.RESIZE_NEXT -> icons.collisionResizeNext
    TimelineCollisionMode.OVERLAP -> icons.collisionOverlap
}
