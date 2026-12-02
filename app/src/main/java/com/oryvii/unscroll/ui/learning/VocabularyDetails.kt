package com.oryvii.unscroll.ui.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.VocabularyWord
import com.oryvii.unscroll.ui.components.localizedText

@Composable
internal fun VocabularyWordRow(word: VocabularyWord, languageTag: String, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        localizedText(word.text, languageTag),
                        style = MaterialTheme.typography.titleLarge.copy(localeList = LocaleList(languageTag))
                    )
                    Text(word.pinyin, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(word.meaning, style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.vocabulary_han_viet, word.hanViet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
internal fun VocabularyDetailsDialog(
    word: VocabularyWord,
    languageTag: String,
    onDismiss: () -> Unit,
    playing: Boolean = false,
    onListen: (() -> Unit)? = null
) {
    val chinese = LocaleList(languageTag)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    localizedText(word.text, languageTag),
                    style = MaterialTheme.typography.headlineMedium.copy(localeList = chinese),
                    modifier = Modifier.weight(1f)
                )
                onListen?.let {
                    IconButton(onClick = it) {
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option)
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(word.pinyin, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.vocabulary_han_viet, word.hanViet))
                    Text(word.meaning)
                }
                word.characters.forEach { entry ->
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (word.characters.size > 1) {
                            Text(
                                stringResource(R.string.vocabulary_character_reading, entry.text, entry.hanViet),
                                style = MaterialTheme.typography.titleMedium.copy(localeList = chinese)
                            )
                        }
                        Text(
                            stringResource(R.string.vocabulary_radical, entry.radical, entry.radicalName),
                            style = MaterialTheme.typography.bodyMedium.copy(localeList = chinese)
                        )
                        Text(stringResource(R.string.vocabulary_structure), style = MaterialTheme.typography.labelLarge)
                        entry.structure.forEach { part ->
                            Text(part, style = MaterialTheme.typography.bodyMedium.copy(localeList = chinese))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.vocabulary_close)) } }
    )
}
