package com.oryvii.unscroll.ui.learning

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oryvii.unscroll.R
import com.oryvii.unscroll.ui.components.localizedText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LearningScreen(onBack: () -> Unit, model: LearningViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val saved by model.saved.collectAsStateWithLifecycle()
    val loadFailed by model.loadFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    // The speech engine starts on the first Listen tap and is released when the screen is stopped or left.
    val speaker = remember { PhraseSpeaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { speaker.shutdown() }
    val speakerState by speaker.state.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<SavedPhrase?>(null) }
    // Listen tapped while the engine is still starting: speak as soon as it is ready, or explain why it cannot.
    LaunchedEffect(speakerState, pending) {
        val request = pending ?: return@LaunchedEffect
        if (speakerState == SpeakerState.STARTING || speakerState == SpeakerState.IDLE) return@LaunchedEffect
        pending = null
        when (speaker.speak(request.phrase.text(request.language), request.language)) {
            SpeakResult.SPOKEN -> Unit
            SpeakResult.ENGINE_STARTING ->
                Toast.makeText(context, R.string.phrase_voice_not_ready, Toast.LENGTH_SHORT).show()
            SpeakResult.ENGINE_UNAVAILABLE ->
                Toast.makeText(context, R.string.phrase_voice_unavailable, Toast.LENGTH_LONG).show()
            SpeakResult.VOICE_MISSING ->
                Toast.makeText(
                    context,
                    resources.getString(R.string.phrase_voice_missing, request.language.name),
                    Toast.LENGTH_LONG
                ).show()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.learning_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_content_description)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val ui = state
        if (ui == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (loadFailed) {
                    Text(
                        text = stringResource(R.string.learning_load_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.spacing_large))
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal)),
            contentPadding = PaddingValues(
                top = dimensionResource(R.dimen.spacing_normal),
                bottom = dimensionResource(R.dimen.spacing_large)
            ),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
        ) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.toggleable(
                            value = ui.settings.enabled,
                            role = Role.Switch,
                            onValueChange = model::setEnabled
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.learning_enable_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.learning_enable_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = ui.settings.enabled, onCheckedChange = null) // the row toggles
                    }
                }
            }
            item {
                SectionCard {
                    Text(
                        text = stringResource(R.string.learning_languages_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.learning_languages_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ui.languages.forEach { language ->
                            val selected = language.tag in ui.settings.languages
                            FilterChip(
                                selected = selected,
                                // The last remaining language cannot be turned off: LearningSettings.withLanguage keeps it.
                                onClick = { model.setLanguage(language, !selected) },
                                label = {
                                    Text(
                                        text = localizedText(language.name, language.tag),
                                        style = MaterialTheme.typography.labelLarge.copy(localeList = LocaleList(language.tag))
                                    )
                                }
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.learning_saved_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (saved.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.learning_saved_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(saved, key = { "${it.phrase.id}:${it.language.tag}" }) { item ->
                    SavedPhraseRow(
                        item = item,
                        onListen = {
                            speaker.start()
                            pending = item
                        },
                        onRemove = { model.remove(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large)), content = content)
    }
}

@Composable
private fun SavedPhraseRow(item: SavedPhrase, onListen: () -> Unit, onRemove: () -> Unit) {
    val phrase = item.phrase
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = localizedText(phrase.text(item.language), item.language.tag),
                    style = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList(item.language.tag)),
                    fontWeight = FontWeight.Bold
                )
                phrase.reading(item.language)?.let { reading ->
                    Text(text = reading, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = phrase.meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onListen) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learning_listen))
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Bookmark,
                    contentDescription = stringResource(R.string.learning_remove_saved),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
