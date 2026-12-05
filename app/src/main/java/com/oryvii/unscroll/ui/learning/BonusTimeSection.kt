package com.oryvii.unscroll.ui.learning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.ui.components.PresetChip
import com.oryvii.unscroll.ui.theme.Motion

/**
 * Bonus settings for the currently selected study language.
 */
@Composable
internal fun BonusTimeContent(
    settings: BonusSettings,
    onUpdate: (BonusSettings) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = settings.enabled,
                    role = Role.Switch,
                    onValueChange = { onUpdate(settings.copy(enabled = it)) }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.bonus_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (settings.allowOverCap) {
                        stringResource(R.string.bonus_no_daily_cap)
                    } else {
                        stringResource(R.string.bonus_description, settings.capMinutes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
            Switch(checked = settings.enabled, onCheckedChange = null)
        }
        AnimatedVisibility(
            visible = settings.enabled,
            enter = Motion.expandEnter,
            exit = Motion.collapseExit
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = dimensionResource(R.dimen.spacing_medium)),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = settings.allowOverCap,
                            role = Role.Switch,
                            onValueChange = { onUpdate(settings.copy(allowOverCap = it)) }
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.bonus_allow_over_cap),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.bonus_allow_over_cap_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
                    Switch(checked = settings.allowOverCap, onCheckedChange = null)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.bonus_ratio),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.bonus_ratio_value, settings.bonusSeconds),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                BonusSettings.BONUS_SECONDS_CHOICES.chunked(5).forEach { rowSeconds ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowSeconds.forEach { seconds ->
                            PresetChip(
                                label = stringResource(R.string.bonus_ratio_value, seconds),
                                isSelected = settings.bonusSeconds == seconds,
                                onClick = { onUpdate(settings.copy(bonusSeconds = seconds)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(
                        R.string.bonus_hint_free_preview,
                        ExerciseEngine.bonusSecondsFor(settings.bonusSeconds, hintFree = true),
                        stringResource(R.string.exercise_toggle_meaning),
                        stringResource(R.string.exercise_toggle_reading)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
