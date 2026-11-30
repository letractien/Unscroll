package com.oryvii.unscroll.ui.learning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

/**
 * The "Bonus time from learning" card of the Language learning screen: a switch and the choice of ratio. It adds
 * no style of its own: it is a [SectionCard] with the same switch row and the same chips as the Earn time screen.
 * The daily cap is fixed ([BonusSettings.DEFAULT_CAP]) and only named in the description.
 */
@Composable
internal fun BonusTimeContent(languageTag: String, allTags: List<String>) {
    val context = LocalContext.current
    val store = remember { BonusSettingsStore(context) }
    var settings by remember(languageTag) { mutableStateOf(store.read(languageTag)) }
    fun update(next: BonusSettings) {
        settings = next
        store.write(languageTag, next, allTags)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = settings.enabled,
                    role = Role.Switch,
                    onValueChange = { update(settings.copy(enabled = it)) }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.bonus_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.bonus_description, settings.capMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = settings.enabled, onCheckedChange = null)
        }
        AnimatedVisibility(
            visible = settings.enabled,
            enter = expandVertically(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)) +
                fadeIn(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)),
            exit = shrinkVertically(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)) +
                fadeOut(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.bonus_ratio),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.bonus_ratio_value, settings.bonusSeconds),
                        style = MaterialTheme.typography.labelMedium,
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
                            SettingChip(
                                label = stringResource(R.string.bonus_ratio_value, seconds),
                                isSelected = settings.bonusSeconds == seconds,
                                onClick = { update(settings.copy(bonusSeconds = seconds)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Equal-width selectable chip, same look as the preset chips of the Earn time screen. */
@Composable
internal fun SettingChip(label: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier.height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
