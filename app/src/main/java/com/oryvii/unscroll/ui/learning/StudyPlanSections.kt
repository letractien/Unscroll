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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.CustomPhrase
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.LearningSource
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

private const val DAILY_CHIPS_PER_ROW = 4

/** How many new sentences a day, in each language. */
@Composable
internal fun DailyAmountContent(settings: LearningSettings, onSelect: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.learning_daily_amount_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.learning_daily_amount_value, settings.dailyNew),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        // Two rows of four: eight chips in one row would be too narrow to tap.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LearningSettings.DAILY_CHOICES.chunked(DAILY_CHIPS_PER_ROW).forEach { amounts ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    amounts.forEach { amount ->
                        SettingChip(
                            label = amount.toString(),
                            isSelected = settings.dailyNew == amount,
                            onClick = { onSelect(amount) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** Built-in sentences or the learner's own, the list of their own, and the form to add one. */
@Composable
internal fun CustomSentencesContent(
    languages: List<StudyLanguage>,
    settings: LearningSettings,
    custom: List<CustomPhrase>,
    onSource: (LearningSource) -> Unit,
    onAdd: (CustomPhrase) -> List<CustomPhrase.Problem>,
    onRemove: (CustomPhrase) -> Unit
) {
    var showForm by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.learning_source_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingChip(
                label = stringResource(R.string.learning_source_samples),
                isSelected = settings.source == LearningSource.SAMPLES,
                onClick = { onSource(LearningSource.SAMPLES) },
                modifier = Modifier.weight(1f)
            )
            SettingChip(
                label = stringResource(R.string.learning_source_mine, custom.size),
                isSelected = settings.source == LearningSource.MINE,
                onClick = { onSource(LearningSource.MINE) },
                modifier = Modifier.weight(1f)
            )
        }
        AnimatedVisibility(
            visible = settings.source == LearningSource.MINE,
            enter = expandVertically(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)) +
                fadeIn(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)),
            exit = shrinkVertically(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)) +
                fadeOut(tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showForm = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text(
                        text = stringResource(R.string.learning_custom_add),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                custom.forEach { entry ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = localizedText(entry.text, entry.language),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        localeList = LocaleList(entry.language)
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = entry.meaning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = { onRemove(entry) },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Text(
                                    text = stringResource(R.string.learning_custom_remove),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (showForm) {
        CustomSentenceDialog(
            languages = languages,
            onDismiss = { showForm = false },
            onSave = { entry ->
                val problems = onAdd(entry)
                if (problems.isEmpty()) showForm = false
                problems
            }
        )
    }
}

/**
 * The form of a sentence of your own. Its fields are the ones of an entry of the phrase files: the language, the
 * sentence and its meaning are required; the reading (for a language that has one), the formula and the note are optional.
 */
@Composable
private fun CustomSentenceDialog(
    languages: List<StudyLanguage>,
    onDismiss: () -> Unit,
    onSave: (CustomPhrase) -> List<CustomPhrase.Problem>
) {
    var languageTag by rememberSaveable { mutableStateOf(languages.first().tag) }
    var text by rememberSaveable { mutableStateOf("") }
    var meaning by rememberSaveable { mutableStateOf("") }
    var reading by rememberSaveable { mutableStateOf("") }
    var grammar by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var problems by remember { mutableStateOf(emptyList<CustomPhrase.Problem>()) }
    val language = languages.firstOrNull { it.tag == languageTag } ?: languages.first()

    val fieldShape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        title = {
            Text(
                text = stringResource(R.string.learning_custom_add),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.learning_custom_form_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.forEach { option ->
                        SettingChip(
                            label = localizedText(option.name, option.tag).text,
                            isSelected = option.tag == languageTag,
                            onClick = { languageTag = option.tag },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.learning_custom_field_text, language.name) + " *") },
                    isError = CustomPhrase.Problem.TEXT in problems,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = meaning,
                    onValueChange = { meaning = it },
                    label = { Text(stringResource(R.string.learning_custom_field_meaning) + " *") },
                    isError = CustomPhrase.Problem.MEANING in problems,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                language.readingSystem?.let { system ->
                    OutlinedTextField(
                        value = reading,
                        onValueChange = { reading = it },
                        label = { Text(stringResource(R.string.learning_custom_field_reading, system)) },
                        shape = fieldShape,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = grammar,
                    onValueChange = { grammar = it },
                    label = { Text(stringResource(R.string.learning_custom_field_formula)) },
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.learning_custom_field_note)) },
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                if (problems.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.learning_custom_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    problems = onSave(
                        CustomPhrase(
                            id = "",
                            language = language.tag,
                            text = text.trim(),
                            meaning = meaning.trim(),
                            reading = if (language.hasReading) reading.trim() else "",
                            grammar = grammar.trim(),
                            note = note.trim()
                        )
                    )
                },
                shape = fieldShape,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = stringResource(R.string.learning_custom_save),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.learning_custom_cancel),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        modifier = Modifier.padding(horizontal = 0.dp)
    )
}
