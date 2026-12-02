package com.oryvii.unscroll.ui.learning

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.Category
import com.oryvii.unscroll.data.learning.CategoryKind
import com.oryvii.unscroll.data.learning.FocusPlan
import com.oryvii.unscroll.data.learning.LearningSource
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.ui.components.localizedText
import kotlinx.coroutines.delay

private const val LIBRARY_PAGE_SIZE = 10

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LearningScreen(onBack: () -> Unit, model: LearningViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val today by model.today.collectAsStateWithLifecycle()
    val saved by model.saved.collectAsStateWithLifecycle()
    val seenIds by model.seenIds.collectAsStateWithLifecycle()
    val loadFailed by model.loadFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    // The speech engine starts on the first Listen tap and is released when the screen is stopped or left.
    val speaker = remember { PhraseSpeaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { speaker.shutdown() }
    val speakerState by speaker.state.collectAsStateWithLifecycle()
    val speakingKey by speaker.speaking.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<SavedPhrase?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var todayExpanded by rememberSaveable { mutableStateOf(false) }
    var savedExpanded by rememberSaveable { mutableStateOf(false) }
    var libraryExpanded by rememberSaveable { mutableStateOf(false) }
    var vocabularyExpanded by rememberSaveable { mutableStateOf(false) }
    var vocabularyLesson by rememberSaveable { mutableIntStateOf(1) }
    var vocabularyWord by rememberSaveable { mutableStateOf<String?>(null) }
    // Listen tapped while the engine is still starting: speak as soon as it is ready, or explain why it cannot.
    LaunchedEffect(speakerState, pending) {
        val request = pending ?: return@LaunchedEffect
        if (speakerState == SpeakerState.STARTING || speakerState == SpeakerState.IDLE) return@LaunchedEffect
        pending = null
        when (speaker.toggle(request.phrase.text(request.language), request.language)) {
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
        val uiLanguage = LocalConfiguration.current.locales[0].language

        // Nhớ ngôn ngữ đang được chọn tab trên UI (mặc định lấy ngôn ngữ đầu tiên đang bật)
        var selectedLanguageTag by rememberSaveable(ui.languages) {
            mutableStateOf(
                ui.languages.firstOrNull { it.tag in ui.settings.languages }?.tag ?: ui.languages.first().tag
            )
        }
        val selectedLanguage = remember(ui.languages, selectedLanguageTag) {
            ui.languages.firstOrNull { it.tag == selectedLanguageTag } ?: ui.languages.first()
        }

        // Tách biệt dữ liệu cho ngôn ngữ đang chọn:
        val languageToday = remember(today, selectedLanguage) {
            today.filter { it.language.tag == selectedLanguage.tag }
        }
        val languageNewCount = remember(languageToday) { languageToday.count { it.phrase.isSentence && it.isNewToday } }
        val languageReviewCount = remember(languageToday) { languageToday.count { it.phrase.isSentence && !it.isNewToday } }

        val languageSaved = remember(saved, selectedLanguage) {
            saved.filter { it.language.tag == selectedLanguage.tag }
        }

        // Lộ trình của ngôn ngữ đang chọn (cấp độ theo manifest: tiếng Anh câu phức B1 trở lên, tiếng Trung đi từ A1 đến B1)
        val visiblePhrases = remember(ui.phrases, categoryFilter, selectedLanguage) {
            ui.phrases.filter { phrase ->
                phrase.isSentence && phrase.inTrackOf(selectedLanguage) &&
                    (categoryFilter == null || phrase.category.id == categoryFilter)
            }
        }
        // Starter lessons of the language (its startWith): mixed across grammar types until all are seen.
        val lessonCategories = remember(ui.categories, selectedLanguage) {
            selectedLanguage.startWith.mapNotNull { id -> ui.categories.firstOrNull { it.id == id } }
        }
        val starterProgress = remember(ui.phrases, lessonCategories, seenIds, selectedLanguage, ui.settings.of(selectedLanguage.tag).source) {
            if (ui.settings.of(selectedLanguage.tag).source != LearningSource.SAMPLES || lessonCategories.isEmpty()) null
            else {
                val starterIds = lessonCategories.mapTo(HashSet()) { it.id }
                val starterPhrases = ui.phrases.filter {
                    it.category.id in starterIds && it.inTrackOf(selectedLanguage)
                }
                val seen = seenIds[selectedLanguage.tag].orEmpty()
                val seenCount = starterPhrases.count { it.id in seen }
                if (seenCount < starterPhrases.size) seenCount to starterPhrases.size else null
            }
        }
        val trackCategories = remember(ui.categories, ui.phrases, selectedLanguage) {
            // The same groups the sentence picker rotates through, so the card names the group that is really in use.
            FocusPlan.groupsOf(ui.categories.filter { it.kind == CategoryKind.SENTENCE }, ui.phrases.filter { it.inTrackOf(selectedLanguage) })
        }
        val listState = rememberLazyListState()
        var libraryLimit by rememberSaveable(selectedLanguage.tag, categoryFilter, libraryExpanded) {
            mutableIntStateOf(LIBRARY_PAGE_SIZE)
        }
        val displayedLibraryPhrases = remember(visiblePhrases, libraryLimit) {
            visiblePhrases.take(libraryLimit)
        }
        val hasMoreLibrary = libraryLimit < visiblePhrases.size
        val vocabulary = ui.vocabulary?.takeIf { it.language == selectedLanguage.tag }
        val lesson = vocabulary?.lessons?.firstOrNull { it.number == vocabularyLesson }
        val definition = lesson?.words?.firstOrNull { it.text == vocabularyWord }
        if (definition != null) {
            val card = remember(definition.text, ui.phrases, selectedLanguage) {
                ui.phrases.firstOrNull {
                    it.category.kind == CategoryKind.WORD && it.supports(selectedLanguage) &&
                        it.text(selectedLanguage) == definition.text
                }
            }
            VocabularyDetailsDialog(
                word = definition,
                languageTag = selectedLanguage.tag,
                playing = speakingKey == PhraseSpeaker.keyOf(definition.text, selectedLanguage),
                onDismiss = { vocabularyWord = null },
                onListen = card?.let { entry ->
                    {
                        speaker.start()
                        pending = SavedPhrase(entry, selectedLanguage)
                    }
                }
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal)),
            contentPadding = PaddingValues(
                top = dimensionResource(R.dimen.spacing_small),
                bottom = dimensionResource(R.dimen.spacing_large)
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "enable_card", contentType = "section_card") {
                SectionCard(highlighted = true) {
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
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = run {
                                    // Say which languages take turns, so a language that was switched off is not a surprise.
                                    val names = ui.languages.filter { it.tag in ui.settings.languages }.joinToString(", ") { it.name }
                                    if (ui.settings.languages.size > 1) stringResource(R.string.learning_enable_turns, names)
                                    else stringResource(R.string.learning_enable_only, names)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = ui.settings.enabled, onCheckedChange = null) // the row toggles
                    }
                }
            }

            // TACH BIET 2 TAB LO TRINH HOC (ENGLISH vs TRADITIONAL CHINESE)
            item(key = "track_tabs", contentType = "track_tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ui.languages.forEach { language ->
                        val isSelectedTab = language.tag == selectedLanguage.tag
                        val isEnabledInSettings = language.tag in ui.settings.languages

                        Surface(
                            onClick = {
                                selectedLanguageTag = language.tag
                                categoryFilter = null
                            },
                            shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                            color = if (isSelectedTab) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                            },
                            border = BorderStroke(
                                if (isSelectedTab) 1.5.dp else 1.dp,
                                if (isSelectedTab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = localizedText(language.name, language.tag),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        localeList = LocaleList(language.tag)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelectedTab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = if (isEnabledInSettings) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    modifier = Modifier.size(8.dp)
                                ) {}
                            }
                        }
                    }
                }
            }

            // Thẻ gộp: Bật/tắt ngôn ngữ + Kế hoạch tập trung (1 Ngày · 1 Tuần · 1 Tháng) gọn gàng
            item(key = "focus_plan_${selectedLanguage.tag}", contentType = "focus_plan") {
                val isTrackEnabled = selectedLanguage.tag in ui.settings.languages
                val canToggleTrack = !(isTrackEnabled && ui.settings.languages.size <= 1)
                FocusPlanCard(
                    language = selectedLanguage,
                    enabled = isTrackEnabled,
                    canToggle = canToggleTrack,
                    onToggle = { checked -> model.setLanguage(selectedLanguage, checked) },
                    categories = trackCategories,
                    newCountToday = languageNewCount,
                    reviewCountToday = languageReviewCount,
                    dailyNew = ui.settings.of(selectedLanguage.tag).dailyNew,
                    uiLanguage = uiLanguage,
                    starterSeen = starterProgress?.first,
                    starterTotal = starterProgress?.second,
                    starterTitle = lessonCategories.singleOrNull()?.title(uiLanguage)
                )
            }

            // Studied today section (chỉ của ngôn ngữ đang chọn)
            item(key = "today_header_${selectedLanguage.tag}", contentType = "collapsible_header") {
                CollapsibleSectionHeader(
                    title = stringResource(R.string.learning_today_title),
                    count = languageToday.size,
                    expanded = todayExpanded,
                    onToggle = { todayExpanded = !todayExpanded },
                    trailing = if (languageToday.isNotEmpty()) {
                        {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (languageNewCount > 0) {
                                    StatusMiniChip(
                                        text = "${stringResource(R.string.learning_today_new)}: $languageNewCount",
                                        highlighted = true
                                    )
                                }
                                if (languageReviewCount > 0) {
                                    StatusMiniChip(
                                        text = "${stringResource(R.string.learning_today_review)}: $languageReviewCount",
                                        highlighted = false
                                    )
                                }
                            }
                        }
                    } else null
                )
            }
            if (todayExpanded) {
                if (languageToday.isEmpty()) {
                    item(key = "today_empty_${selectedLanguage.tag}", contentType = "empty_card") {
                        EmptyInfoCard(
                            message = stringResource(R.string.learning_today_empty)
                        )
                    }
                } else {
                    items(languageToday, key = { "today:${it.phrase.id}:${it.language.tag}" }, contentType = { "today_phrase" }) { item ->
                        TodayPhraseRow(
                            item = item,
                            uiLanguage = uiLanguage,
                            speakingKey = speakingKey,
                            onListen = {
                                speaker.start()
                                pending = SavedPhrase(item.phrase, item.language)
                            },
                            onToggleFavorite = { model.toggleTodayFavorite(item) }
                        )
                    }
                }
            }

            // Saved sentences section (chỉ của ngôn ngữ đang chọn)
            item(key = "saved_header_${selectedLanguage.tag}", contentType = "collapsible_header") {
                CollapsibleSectionHeader(
                    title = stringResource(R.string.learning_saved_title),
                    count = languageSaved.size,
                    expanded = savedExpanded,
                    onToggle = { savedExpanded = !savedExpanded }
                )
            }
            if (savedExpanded) {
                if (languageSaved.isEmpty()) {
                    item(key = "saved_empty_${selectedLanguage.tag}", contentType = "empty_card") {
                        EmptyInfoCard(
                            message = stringResource(R.string.learning_saved_empty)
                        )
                    }
                } else {
                    items(languageSaved, key = { "${it.phrase.id}:${it.language.tag}" }, contentType = { "saved_phrase" }) { item ->
                        SavedPhraseRow(
                            item = item,
                            uiLanguage = uiLanguage,
                            speakingKey = speakingKey,
                            onListen = {
                                speaker.start()
                                pending = item
                            },
                            onRemove = { model.remove(item) }
                        )
                    }
                }
            }

            // Gom gọn các tùy chọn cài đặt vào 1 card duy nhất
            item(key = "learning_settings_card_${selectedLanguage.tag}", contentType = "section_card") {
                val own = ui.settings.of(selectedLanguage.tag)
                SectionCard {
                    // The card changes the language of the selected tab only, and says which one.
                    Text(
                        text = localizedText(selectedLanguage.name, selectedLanguage.tag),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    DailyAmountContent(dailyNew = own.dailyNew, onSelect = { model.setDailyNew(selectedLanguage, it) })
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    Spacer(Modifier.height(14.dp))
                    CustomSentencesContent(
                        language = selectedLanguage,
                        source = own.source,
                        custom = ui.custom.filter { it.language == selectedLanguage.tag },
                        onSource = { model.setSource(selectedLanguage, it) },
                        onAdd = model::addCustom,
                        onRemove = model::removeCustom
                    )
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    Spacer(Modifier.height(14.dp))
                    BonusTimeContent(languageTag = selectedLanguage.tag, allTags = ui.languages.map { it.tag })
                }
            }

            if (vocabulary != null && lesson != null) {
                item(key = "vocabulary_header", contentType = "collapsible_header") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.vocabulary_title),
                        count = vocabulary.lessons.sumOf { it.words.size },
                        expanded = vocabularyExpanded,
                        onToggle = { vocabularyExpanded = !vocabularyExpanded }
                    )
                }
                if (vocabularyExpanded) {
                    item(key = "vocabulary_lessons", contentType = "filter_row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(vocabulary.lessons, key = { it.number }) { candidate ->
                                TealFilterPill(
                                    selected = lesson.number == candidate.number,
                                    onClick = { vocabularyLesson = candidate.number },
                                    label = stringResource(R.string.vocabulary_lesson, candidate.number, candidate.words.size)
                                )
                            }
                        }
                    }
                    items(
                        lesson.words,
                        key = { "vocab:${lesson.number}:${it.text}" },
                        contentType = { "vocabulary_word" }
                    ) { word ->
                        VocabularyWordRow(word, selectedLanguage.tag, onOpen = { vocabularyWord = word.text })
                    }
                }
            }

            // Library: câu của ngôn ngữ đang chọn, hiện 10 câu đầu và tự động nạp thêm khi cuộn gần cuối
            if (visiblePhrases.isNotEmpty()) {
                item(key = "library_header_${selectedLanguage.tag}", contentType = "collapsible_header") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.learning_library_header),
                        count = visiblePhrases.size,
                        expanded = libraryExpanded,
                        onToggle = { libraryExpanded = !libraryExpanded }
                    )
                }
                if (libraryExpanded) {
                    item(key = "library_filters_${selectedLanguage.tag}", contentType = "filter_row") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            item(key = "cat:all", contentType = "filter_pill") {
                                TealFilterPill(
                                    selected = categoryFilter == null,
                                    onClick = { categoryFilter = null },
                                    label = stringResource(R.string.learning_library_all)
                                )
                            }
                            items(trackCategories, key = { "cat:${it.id}" }, contentType = { "filter_pill" }) { category ->
                                TealFilterPill(
                                    selected = categoryFilter == category.id,
                                    onClick = { categoryFilter = category.id },
                                    label = category.title(uiLanguage)
                                )
                            }
                        }
                    }
                    items(
                        displayedLibraryPhrases,
                        key = { "lib:${selectedLanguage.tag}:${it.id}" },
                        contentType = { "library_phrase" }
                    ) { phrase ->
                        LibraryPhraseCard(
                            phrase = phrase,
                            language = selectedLanguage,
                            uiLanguage = uiLanguage,
                            speakingKey = speakingKey,
                            onListen = {
                                speaker.start()
                                pending = SavedPhrase(phrase, selectedLanguage)
                            }
                        )
                    }
                    if (hasMoreLibrary) {
                        item(
                            key = "library_load_more_${selectedLanguage.tag}_$libraryLimit",
                            contentType = "loading_more"
                        ) {
                            LaunchedEffect(libraryLimit, visiblePhrases.size) {
                                delay(180)
                                libraryLimit = (libraryLimit + LIBRARY_PAGE_SIZE).coerceAtMost(visiblePhrases.size)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionCard(
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            },
            contentColor = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_normal)), content = content)
    }
}

@Composable
private fun CollapsibleSectionHeader(
    title: String,
    count: Int?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (count != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (trailing != null) {
                trailing()
                Spacer(modifier = Modifier.width(8.dp))
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun StatusMiniChip(text: String, highlighted: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun TealFilterPill(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    localeTag: String? = null
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (selected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
    ) {
        val baseStyle = MaterialTheme.typography.labelMedium
        val styledColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
        if (localeTag != null) {
            Text(
                text = localizedText(label, localeTag),
                style = baseStyle.copy(localeList = LocaleList(localeTag)),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = styledColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        } else {
            Text(
                text = label,
                style = baseStyle,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = styledColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun EmptyInfoCard(message: String) {
    Surface(
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun TodayPhraseRow(
    item: TodayPhrase,
    uiLanguage: String,
    speakingKey: String?,
    onListen: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val phrase = item.phrase
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StatusMiniChip(
                        text = stringResource(
                            if (item.isNewToday) R.string.learning_today_new else R.string.learning_today_review
                        ),
                        highlighted = item.isNewToday
                    )
                    PhraseBadge(
                        text = stringResource(
                            R.string.phrase_card_label,
                            phrase.level(item.language).name,
                            phrase.category.title(uiLanguage)
                        )
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (item.favorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(
                            if (item.favorite) R.string.learning_remove_saved else R.string.learning_save_sentence
                        ),
                        tint = if (item.favorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            PhraseLanguageLine(
                phrase = phrase,
                language = item.language,
                showLanguageLabel = false,
                speakingKey = speakingKey,
                onListen = onListen
            )

            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = localizedText(phrase.meaning, phrase.meaningTag),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun SavedPhraseRow(
    item: SavedPhrase,
    uiLanguage: String,
    speakingKey: String?,
    onListen: () -> Unit,
    onRemove: () -> Unit
) {
    val phrase = item.phrase
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    PhraseBadge(
                        text = stringResource(
                            R.string.phrase_card_label,
                            phrase.level(item.language).name,
                            phrase.category.title(uiLanguage)
                        )
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = stringResource(R.string.learning_remove_saved),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            PhraseLanguageLine(
                phrase = phrase,
                language = item.language,
                showLanguageLabel = false,
                speakingKey = speakingKey,
                onListen = onListen
            )

            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = localizedText(phrase.meaning, phrase.meaningTag),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun FocusPlanCard(
    language: StudyLanguage,
    enabled: Boolean,
    canToggle: Boolean,
    onToggle: (Boolean) -> Unit,
    categories: List<Category>,
    newCountToday: Int,
    reviewCountToday: Int,
    dailyNew: Int,
    uiLanguage: String,
    /** Progress through the mixed starter grammar phase; while active it replaces the weekly group label. */
    starterSeen: Int? = null,
    starterTotal: Int? = null,
    starterTitle: String? = null,
    nowMs: Long = remember { System.currentTimeMillis() }
) {
    val weekGroup = remember(categories, nowMs) {
        FocusPlan.groupOfTheWeek(categories, nowMs)
    }
    val weekNum = remember(nowMs) { FocusPlan.weekInMonth(nowMs) }
    val monthGroups = remember(categories, nowMs) {
        FocusPlan.currentMonthGroups(categories, nowMs)
    }
    val levelRange = remember(language.levels) {
        val ordered = language.levels.sortedBy { it.ordinal }
        when {
            ordered.size >= 2 -> "${ordered.first().name}–${ordered.last().name}"
            ordered.size == 1 -> ordered.first().name
            else -> ""
        }
    }
    val inStarterPhase = starterSeen != null && starterTotal != null && starterSeen < starterTotal

    SectionCard {
        // Header: Cấp độ + Switch bật/tắt gọn trên 1 hàng (không lặp tên ngôn ngữ đã có ở Tab)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = enabled,
                    enabled = canToggle,
                    role = Role.Switch,
                    onValueChange = onToggle
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    if (language.simplestFirst) R.string.learning_track_beginner_subtitle
                    else R.string.learning_track_complex_subtitle,
                    levelRange
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = enabled,
                enabled = canToggle,
                onCheckedChange = null
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        Spacer(Modifier.height(10.dp))

        // 1 Day: 1 dòng gọn (nhãn trái · tiến độ phải)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.learning_focus_daily_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(
                    R.string.learning_focus_daily_desc,
                    newCountToday,
                    dailyNew,
                    reviewCountToday
                ),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(8.dp))

        // 1 Week (hoặc Lesson): 1 dòng gọn
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.learning_focus_week_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                ) {
                    Text(
                        text = if (inStarterPhase) {
                            stringResource(R.string.learning_focus_lesson_badge, starterSeen, starterTotal)
                        } else {
                            stringResource(R.string.learning_focus_week_badge, weekNum)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (inStarterPhase) {
                    starterTitle ?: stringResource(R.string.learning_focus_lesson_mixed)
                } else {
                    weekGroup?.title(uiLanguage) ?: ""
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 1 Month: Nhãn + lưới 2×2 gọn gàng, không đoạn văn dài
        if (monthGroups.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.learning_focus_month_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                monthGroups.withIndex().toList().chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEach { (idx, cat) ->
                            val isCurrentWeek = (idx + 1) == weekNum
                            Surface(
                                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                                color = if (isCurrentWeek) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                                },
                                border = if (isCurrentWeek) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.learning_focus_month_week_item,
                                        idx + 1,
                                        cat.title(uiLanguage)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isCurrentWeek) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrentWeek) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryPhraseCard(
    phrase: Phrase,
    language: StudyLanguage,
    uiLanguage: String,
    speakingKey: String?,
    onListen: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhraseBadge(
                text = stringResource(
                    R.string.phrase_card_label,
                    phrase.level(language).name,
                    phrase.category.title(uiLanguage)
                )
            )

            PhraseLanguageLine(
                phrase = phrase,
                language = language,
                showLanguageLabel = false,
                speakingKey = speakingKey,
                onListen = onListen
            )

            Surface(
                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Text(
                        text = localizedText(phrase.meaning, phrase.meaningTag),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    phrase.grammar(language).takeIf { it.isNotBlank() }?.let { hint ->
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = localizedText(hint, language.tag),
                            style = MaterialTheme.typography.bodySmall.copy(
                                localeList = LocaleList(language.tag)
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhraseBadge(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun PhraseLanguageLine(
    phrase: Phrase,
    language: StudyLanguage,
    showLanguageLabel: Boolean,
    speakingKey: String?,
    onListen: () -> Unit
) {
    val playing = speakingKey == PhraseSpeaker.keyOf(phrase.text(language), language)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (showLanguageLabel) {
                Text(
                    text = localizedText(language.name, language.tag),
                    style = MaterialTheme.typography.labelSmall.copy(
                        localeList = LocaleList(language.tag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = localizedText(phrase.text(language), language.tag),
                style = MaterialTheme.typography.bodyMedium.copy(
                    localeList = LocaleList(language.tag)
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            phrase.reading(language)?.let { reading ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = reading,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        FilledTonalIconButton(
            onClick = onListen,
            modifier = Modifier.size(34.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.learning_listen),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
