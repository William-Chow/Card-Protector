package com.kotlin.card.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kotlin.card.R
import com.kotlin.card.ui.theme.successAccent

/**
 * The Photo tab's body: what the photo screen does, and the share-sheet shortcut
 * that makes it a two-tap job. The button that starts it is the main CTA at the
 * bottom of the screen, the same place every other tab puts its main action.
 */
@Composable
internal fun PhotoIntro() {
    val colors = MaterialTheme.colorScheme
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.photo_intro_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.photo_intro_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.photo_intro_tip),
                style = MaterialTheme.typography.bodySmall,
                color = colors.successAccent
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.photo_privacy),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}
