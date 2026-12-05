package com.oryvii.unscroll.ui.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.VocabularyWord
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

@Composable
internal fun VocabularyWordRow(
    word: VocabularyWord,
    languageTag: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
    ) {
        Row(
            Modifier.padding(
                horizontal = dimensionResource(R.dimen.spacing_normal),
                vertical = dimensionResource(R.dimen.spacing_medium)
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        localizedText(word.text, languageTag),
                        style = MaterialTheme.typography.titleLarge.copy(localeList = LocaleList(languageTag)),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (word.pinyin.isNotBlank()) Text(
                        word.pinyin,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    word.meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (word.hanViet.isNotBlank()) Text(
                    stringResource(R.string.vocabulary_han_viet, word.hanViet),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        title = { VocabularyWordHeading(word, languageTag, playing, onListen) },
        text = {
            VocabularyWordNotes(
                word = word,
                languageTag = languageTag,
                modifier = Modifier
                    .heightIn(max = dimensionResource(R.dimen.dialog_content_max_height))
                    .verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vocabulary_close), fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
internal fun VocabularyWordHeading(
    word: VocabularyWord,
    languageTag: String,
    playing: Boolean,
    onListen: (() -> Unit)?
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            localizedText(word.text, languageTag),
            style = MaterialTheme.typography.headlineMedium.copy(localeList = LocaleList(languageTag)),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        onListen?.let {
            IconButton(onClick = it) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun VocabularyWordNotes(word: VocabularyWord, languageTag: String, modifier: Modifier = Modifier) {
    val studyLocale = LocaleList(languageTag)
    val tightSpacing = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_tiny))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_medium))) {
        Column(verticalArrangement = tightSpacing) {
            if (word.pinyin.isNotBlank()) {
                Text(word.pinyin, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (word.hanViet.isNotBlank()) {
                Text(stringResource(R.string.vocabulary_han_viet, word.hanViet), style = MaterialTheme.typography.bodyMedium)
            }
            Text(word.meaning, style = MaterialTheme.typography.bodyMedium)
        }
        word.characters.forEach { entry ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(verticalArrangement = tightSpacing) {
                if (word.characters.size > 1) {
                    Text(
                        stringResource(R.string.vocabulary_character_reading, entry.text, entry.hanViet),
                        style = MaterialTheme.typography.titleMedium.copy(localeList = studyLocale)
                    )
                }
                Text(
                    stringResource(R.string.vocabulary_radical, entry.radical, entry.radicalName),
                    style = MaterialTheme.typography.bodyMedium.copy(localeList = studyLocale)
                )
                Text(stringResource(R.string.vocabulary_structure), style = MaterialTheme.typography.labelLarge)
                entry.structure.forEach { part ->
                    Text(part, style = MaterialTheme.typography.bodyMedium.copy(localeList = studyLocale))
                }
                if (entry.mnemonic.isNotBlank()) {
                    Text(stringResource(R.string.vocabulary_mnemonic), style = MaterialTheme.typography.labelLarge)
                    Text(entry.mnemonic, style = MaterialTheme.typography.bodyMedium.copy(localeList = studyLocale))
                }
            }
        }
    }
}
