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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.aleshin.features.home.impl.domain.entities.TimelineCollisionMode
import ru.aleshin.features.home.impl.presentation.theme.HomeThemeRes
import ru.aleshin.features.home.impl.presentation.theme.tokens.HomeIcons
import ru.aleshin.features.home.impl.presentation.theme.tokens.HomeStrings

/**
 * Shows the current drag mode and switches to the next one on click.
 */
@Composable
internal fun TimelineCollisionModeButton(
    modifier: Modifier = Modifier,
    mode: TimelineCollisionMode,
    enabled: Boolean,
    onModeChange: (TimelineCollisionMode) -> Unit,
) {
    val title = mode.fetchTitle(HomeThemeRes.strings)
    val description = "${HomeThemeRes.strings.collisionModeIconDesc}: $title"

    Surface(
        modifier = modifier.semantics { contentDescription = description },
        onClick = { onModeChange(mode.next()) },
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shadowElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(mode.fetchIcon(HomeThemeRes.icons)),
                contentDescription = null,
            )
            Text(
                text = title,
                maxLines = 1,
                style = MaterialTheme.typography.labelLarge,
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
