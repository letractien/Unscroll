package com.oryvii.unscroll.ui.learning

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.BonusBankStore
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.Category
import com.oryvii.unscroll.data.learning.CategoryKind
import com.oryvii.unscroll.data.learning.CourseLesson
import com.oryvii.unscroll.data.learning.FocusPlan
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.data.learning.SentenceUnlock
import com.oryvii.unscroll.data.learning.studyTrack
import com.oryvii.unscroll.ui.block.BlockConstants
import com.oryvii.unscroll.ui.components.AnimatedExpandChevron
import com.oryvii.unscroll.ui.components.AvailableTimeRow
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.theme.Motion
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

    val bonusBank = remember(context) { BonusBankStore(context) }
    var bonusBalanceMs by remember(bonusBank) { mutableLongStateOf(bonusBank.balanceMs()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { bonusBalanceMs = bonusBank.balanceMs() }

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
    fun reportSpeakResult(result: SpeakResult, language: StudyLanguage) {
        when (result) {
            SpeakResult.SPOKEN -> Unit
            SpeakResult.ENGINE_STARTING ->
                Toast.makeText(context, R.string.phrase_voice_not_ready, Toast.LENGTH_SHORT).show()
            SpeakResult.ENGINE_UNAVAILABLE ->
                Toast.makeText(context, R.string.phrase_voice_unavailable, Toast.LENGTH_LONG).show()
            SpeakResult.PLAYBACK_FAILED ->
                Toast.makeText(context, R.string.exercise_audio_failed, Toast.LENGTH_SHORT).show()
            SpeakResult.VOICE_MISSING ->
                Toast.makeText(
                    context,
                    resources.getString(R.string.phrase_voice_missing, language.name),
                    Toast.LENGTH_LONG
                ).show()
        }
    }

    // Bundled offline recordings play immediately without binding Android's TextToSpeech engine.
    fun playPhrase(phrase: Phrase, language: StudyLanguage) {
        val text = phrase.text(language)
        if (speaker.hasRecording(text, language)) {
            pending = null
            reportSpeakResult(speaker.toggle(text, language), language)
        } else {
            speaker.start()
            pending = SavedPhrase(phrase, language)
        }
    }

    // Listen tapped while the TTS engine is still starting: speak as soon as it is ready, or explain why it cannot.
    LaunchedEffect(speakerState, pending) {
        val request = pending ?: return@LaunchedEffect
        if (speakerState == SpeakerState.STARTING || speakerState == SpeakerState.IDLE) return@LaunchedEffect
        pending = null
        reportSpeakResult(speaker.toggle(request.phrase.text(request.language), request.language), request.language)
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
        val todayCounts = remember(languageToday) { languageToday.groupingBy { it.status }.eachCount() }

        val languageSaved = remember(saved, selectedLanguage) {
            saved.filter { it.language.tag == selectedLanguage.tag }
        }

        // Lộ trình của ngôn ngữ đang chọn (lọc 1 lần duy nhất cho cả thư viện, bài mở đầu và nhóm tuần)
        val trackPhrases = remember(ui.phrases, selectedLanguage) {
            ui.phrases.filter { it.inTrackOf(selectedLanguage) }
        }
        val source = ui.settings.of(selectedLanguage.tag).source
        val course = remember(ui.phrases, selectedLanguage, source) { ui.phrases.studyTrack(selectedLanguage, source) }
        val hasWordCards = remember(course) { SentenceUnlock.usesWordsFirst(course) }
        val visiblePhrases = remember(trackPhrases, categoryFilter) {
            trackPhrases.filter { phrase ->
                phrase.isSentence && (categoryFilter == null || phrase.category.id == categoryFilter)
            }
        }
        val activeLesson = remember(course, seenIds, selectedLanguage) {
            CourseLesson.active(course, seenIds[selectedLanguage.tag].orEmpty())
        }
        val trackCategories = remember(ui.categories, course) {
            FocusPlan.groupsOf(ui.categories.filter { it.kind == CategoryKind.SENTENCE }, course)
        }
        val listState = rememberLazyListState()
        var libraryLimit by rememberSaveable(selectedLanguage.tag, categoryFilter, libraryExpanded) {
            mutableIntStateOf(LIBRARY_PAGE_SIZE)
        }
        val displayedLibraryPhrases = remember(visiblePhrases, libraryLimit) {
            visiblePhrases.take(libraryLimit)
        }
        val hasMoreLibrary = libraryLimit < visiblePhrases.size
        val enabledLanguageNames = remember(ui.languages, ui.settings.languages) {
            ui.languages.filter { it.tag in ui.settings.languages }.joinToString(", ") { it.name }
        }
        val customForLanguage = remember(ui.custom, selectedLanguage.tag) {
            ui.custom.filter { it.language == selectedLanguage.tag }
        }
        val vocabulary = remember(ui.vocabulary, selectedLanguage, trackPhrases) {
            ui.vocabulary?.takeIf { it.language == selectedLanguage.tag }
                ?: VocabularyReference.fromWordCards(selectedLanguage, trackPhrases)
        }
        val vocabularyCount = remember(vocabulary) {
            vocabulary?.lessons?.sumOf { it.words.size } ?: 0
        }
        val lesson = remember(vocabulary, vocabularyLesson) {
            vocabulary?.lessons?.firstOrNull { it.number == vocabularyLesson } ?: vocabulary?.lessons?.firstOrNull()
        }
        val definition = remember(lesson, vocabularyWord) {
            lesson?.words?.firstOrNull { it.text == vocabularyWord }
        }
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
                onListen = card?.let { entry -> { playPhrase(entry, selectedLanguage) } }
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
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
        ) {
            item(key = "available_bonus_time", contentType = "section_card") {
                SectionCard(highlighted = true) {
                    AvailableTimeRow(
                        title = stringResource(R.string.bonus_available_time),
                        remainingMs = bonusBalanceMs
                    )
                }
            }
            item(key = "enable_card", contentType = "section_card") {
                SectionCard(highlighted = true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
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
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (ui.settings.languages.size > 1) {
                                    stringResource(R.string.learning_enable_turns, enabledLanguageNames)
                                } else {
                                    stringResource(R.string.learning_enable_only, enabledLanguageNames)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                        }
                        Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
                        Switch(checked = ui.settings.enabled, onCheckedChange = null) // the row toggles
                    }
                }
            }

            // Separate study language tabs
            item(key = "track_tabs", contentType = "track_tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                ) {
                    ui.languages.forEach { language ->
                        val isSelectedTab = language.tag == selectedLanguage.tag
                        val isEnabledInSettings = language.tag in ui.settings.languages
                        val tabContainer by animateColorAsState(
                            targetValue = if (isSelectedTab) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                            },
                            animationSpec = Motion.fastColorSpec,
                            label = "languageTabContainer"
                        )
                        val tabBorder by animateColorAsState(
                            targetValue = if (isSelectedTab) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            },
                            animationSpec = Motion.fastColorSpec,
                            label = "languageTabBorder"
                        )
                        val tabTextColor by animateColorAsState(
                            targetValue = if (isSelectedTab) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            animationSpec = Motion.fastColorSpec,
                            label = "languageTabText"
                        )
                        val statusDotColor by animateColorAsState(
                            targetValue = if (isEnabledInSettings) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            animationSpec = Motion.fastColorSpec,
                            label = "languageTabDot"
                        )

                        Surface(
                            onClick = {
                                selectedLanguageTag = language.tag
                                categoryFilter = null
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = tabContainer,
                            border = BorderStroke(if (isSelectedTab) 1.5.dp else 1.dp, tabBorder),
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
                                    color = tabTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = statusDotColor,
                                    modifier = Modifier.size(8.dp)
                                ) {}
                            }
                        }
                    }
                }
            }

            // Combined card: toggle language + focus plan (Day / Week / Month)
            item(key = "focus_plan_${selectedLanguage.tag}", contentType = "focus_plan") {
                val isTrackEnabled = selectedLanguage.tag in ui.settings.languages
                val canToggleTrack = !(isTrackEnabled && ui.settings.languages.size <= 1)
                FocusPlanCard(
                    language = selectedLanguage,
                    hasWordCards = hasWordCards,
                    enabled = isTrackEnabled,
                    canToggle = canToggleTrack,
                    onToggle = { checked -> model.setLanguage(selectedLanguage, checked) },
                    categories = trackCategories,
                    // A course with word cards has an allowance for new words and one for new sentences.
                    newToday = languageToday.count {
                        it.status == TodayCardStatus.NEW && (!it.phrase.isSentence || !hasWordCards)
                    },
                    newSentencesToday = if (hasWordCards) {
                        languageToday.count { it.status == TodayCardStatus.NEW && it.phrase.isSentence }
                    } else null,
                    reviewsToday = todayCounts[TodayCardStatus.REVIEW] ?: 0,
                    dailyNew = ui.settings.of(selectedLanguage.tag).dailyNew,
                    uiLanguage = uiLanguage,
                    activeLesson = activeLesson
                )
            }

            // Studied today section (for the selected language only)
            item(key = "today_header_${selectedLanguage.tag}", contentType = "collapsible_header") {
                CollapsibleSectionHeader(
                    title = stringResource(R.string.learning_today_title),
                    count = languageToday.size,
                    expanded = todayExpanded,
                    onToggle = { todayExpanded = !todayExpanded }
                )
            }
            if (todayExpanded) {
                if (languageToday.isEmpty()) {
                    item(key = "today_empty_${selectedLanguage.tag}", contentType = "empty_card") {
                        EmptyInfoCard(
                            message = stringResource(R.string.learning_today_empty),
                            modifier = Modifier.animateItem()
                        )
                    }
                } else {
                    items(languageToday, key = { "today:${it.phrase.id}:${it.language.tag}" }, contentType = { "today_phrase" }) { item ->
                        LearningPhraseCard(
                            phrase = item.phrase,
                            language = item.language,
                            uiLanguage = uiLanguage,
                            speakingKey = speakingKey,
                            favorite = item.favorite,
                            statusText = stringResource(
                                when (item.status) {
                                    TodayCardStatus.NEW -> R.string.learning_today_new
                                    TodayCardStatus.REVIEW -> R.string.learning_today_review
                                }
                            ),
                            statusHighlighted = item.status == TodayCardStatus.NEW,
                            onListen = { playPhrase(item.phrase, item.language) },
                            onBookmarkClick = { model.toggleTodayFavorite(item) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }

            // Saved sentences section (for the selected language only)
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
                            message = stringResource(R.string.learning_saved_empty),
                            modifier = Modifier.animateItem()
                        )
                    }
                } else {
                    items(languageSaved, key = { "${it.phrase.id}:${it.language.tag}" }, contentType = { "saved_phrase" }) { item ->
                        LearningPhraseCard(
                            phrase = item.phrase,
                            language = item.language,
                            uiLanguage = uiLanguage,
                            speakingKey = speakingKey,
                            favorite = true,
                            onListen = { playPhrase(item.phrase, item.language) },
                            onBookmarkClick = { model.remove(item) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }

            // Combined settings card for the selected language
            item(key = "learning_settings_card_${selectedLanguage.tag}", contentType = "section_card") {
                val own = ui.settings.of(selectedLanguage.tag)
                val bonus = ui.bonusByLanguage[selectedLanguage.tag] ?: BonusSettings()
                SectionCard {
                    // The card changes the language of the selected tab only, and says which one.
                    Text(
                        text = localizedText(selectedLanguage.name, selectedLanguage.tag),
                        style = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList(selectedLanguage.tag)),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(dimensionResource(R.dimen.spacing_medium)))
                    DailyAmountContent(
                        dailyNew = own.dailyNew,
                        wordsAndSentences = hasWordCards,
                        onSelect = { model.setDailyNew(selectedLanguage, it) }
                    )
                    Spacer(Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                    CustomSentencesContent(
                        language = selectedLanguage,
                        source = own.source,
                        custom = customForLanguage,
                        onSource = { model.setSource(selectedLanguage, it) },
                        onAdd = model::addCustom,
                        onRemove = model::removeCustom
                    )
                    Spacer(Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                    BonusTimeContent(
                        settings = bonus,
                        onUpdate = { model.setBonusSettings(selectedLanguage.tag, it) }
                    )
                }
            }

            if (vocabulary != null && lesson != null) {
                item(key = "vocabulary_header", contentType = "collapsible_header") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.vocabulary_title),
                        count = vocabularyCount,
                        expanded = vocabularyExpanded,
                        onToggle = { vocabularyExpanded = !vocabularyExpanded }
                    )
                }
                if (vocabularyExpanded) {
                    item(key = "vocabulary_lessons", contentType = "filter_row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(vocabulary.lessons, key = { it.number }, contentType = { "filter_pill" }) { candidate ->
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
                        VocabularyWordRow(
                            word = word,
                            languageTag = selectedLanguage.tag,
                            onOpen = { vocabularyWord = word.text },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }

            // Library: sentences of the selected language, paged 10 at a time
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
                            onListen = { playPhrase(phrase, selectedLanguage) },
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (hasMoreLibrary) {
                        item(
                            key = "library_load_more_${selectedLanguage.tag}_$libraryLimit",
                            contentType = "loading_more"
                        ) {
                            LaunchedEffect(libraryLimit, visiblePhrases.size) {
                                delay(16)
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
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
            },
            contentColor = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(LimitConfigConstants.PADDING_MEDIUM.dp), content = content)
    }
}

@Composable
private fun CollapsibleSectionHeader(
    title: String,
    count: Int?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onToggle,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = LimitConfigConstants.PADDING_MEDIUM.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                // The title is measured first at its full width: it is never cut, the free space goes to the spacer after it.
                maxLines = 1,
                softWrap = false
            )
            if (count != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            AnimatedExpandChevron(
                expanded = expanded,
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
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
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
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = Motion.fastColorSpec,
        label = "filterPillContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = Motion.fastColorSpec,
        label = "filterPillContent"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        border = if (selected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
    ) {
        val baseStyle = MaterialTheme.typography.labelMedium
        if (localeTag != null) {
            Text(
                text = localizedText(label, localeTag),
                style = baseStyle.copy(localeList = LocaleList(localeTag)),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        } else {
            Text(
                text = label,
                style = baseStyle,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun EmptyInfoCard(message: String, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal), vertical = 14.dp)
        )
    }
}

@Composable
private fun LearningPhraseCard(
    phrase: Phrase,
    language: StudyLanguage,
    uiLanguage: String,
    speakingKey: String?,
    favorite: Boolean,
    onListen: () -> Unit,
    onBookmarkClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusText: String? = null,
    statusHighlighted: Boolean = false
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal), vertical = dimensionResource(R.dimen.spacing_medium))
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
                    if (statusText != null) {
                        StatusMiniChip(text = statusText, highlighted = statusHighlighted)
                    }
                    PhraseBadge(
                        text = stringResource(
                            R.string.phrase_card_label,
                            phrase.level(language).name,
                            phrase.category.title(uiLanguage)
                        )
                    )
                }
                IconButton(
                    onClick = onBookmarkClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = if (favorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(
                            if (favorite) R.string.learning_remove_saved else R.string.learning_save_sentence
                        ),
                        tint = if (favorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
                    )
                }
            }

            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))

            PhraseLanguageLine(
                phrase = phrase,
                language = language,
                showLanguageLabel = false,
                speakingKey = speakingKey,
                onListen = onListen
            )

            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = BlockConstants.CARD_INNER_ALPHA),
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
    hasWordCards: Boolean,
    enabled: Boolean,
    canToggle: Boolean,
    onToggle: (Boolean) -> Unit,
    categories: List<Category>,
    newToday: Int,
    newSentencesToday: Int?,
    reviewsToday: Int,
    dailyNew: Int,
    uiLanguage: String,
    activeLesson: CourseLesson?,
    nowMs: Long = remember { System.currentTimeMillis() }
) {
    val weekGroup = remember(categories, nowMs) {
        FocusPlan.groupOfTheWeek(categories, nowMs)
    }
    val weekNum = remember(nowMs) { FocusPlan.weekInMonth(nowMs) }
    var monthExpanded by rememberSaveable(language.tag) { mutableStateOf(false) }
    val monthGroups = remember(categories, nowMs) {
        FocusPlan.currentMonthGroups(categories, nowMs)
    }
    val monthRows = remember(monthGroups) {
        monthGroups.withIndex().toList().chunked(2)
    }
    val levelRange = remember(language.levels) {
        val ordered = language.levels.sortedBy { it.ordinal }
        when {
            ordered.size >= 2 -> "${ordered.first().name}–${ordered.last().name}"
            ordered.size == 1 -> ordered.first().name
            else -> ""
        }
    }

    SectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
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
                    if (hasWordCards || language.simplestFirst) R.string.learning_track_beginner_subtitle
                    else R.string.learning_track_sentences_subtitle,
                    levelRange
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(dimensionResource(R.dimen.spacing_medium)))
            Switch(
                checked = enabled,
                enabled = canToggle,
                onCheckedChange = null
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Spacer(Modifier.height(10.dp))

        // Daily activity and the remaining new-card allowance are independent of lesson progress.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = stringResource(R.string.learning_focus_daily_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    text = if (newSentencesToday == null) {
                        stringResource(R.string.learning_focus_daily_desc, newToday, dailyNew)
                    } else {
                        stringResource(R.string.learning_focus_daily_words_desc, newToday, newSentencesToday, dailyNew)
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End
                )
                if (newToday >= dailyNew && (newSentencesToday ?: dailyNew) >= dailyNew) {
                    Text(
                        text = stringResource(R.string.learning_focus_daily_full),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.learning_focus_daily_reviews, reviewsToday),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeLesson != null || weekGroup != null) {
            Spacer(Modifier.height(dimensionResource(R.dimen.spacing_small)))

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
                        text = if (activeLesson != null) stringResource(R.string.learning_focus_lesson_title, activeLesson.number)
                            else stringResource(R.string.learning_focus_week_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ) {
                        Text(
                            text = if (activeLesson != null) {
                                stringResource(R.string.learning_focus_lesson_badge, activeLesson.seen, activeLesson.total)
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
                if (activeLesson == null) {
                    Spacer(Modifier.width(dimensionResource(R.dimen.spacing_small)))
                    Text(
                        text = weekGroup?.title(uiLanguage).orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 1 Month: compact 2x2 grid
        if (activeLesson == null && monthRows.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CollapsibleSectionHeader(
                title = stringResource(R.string.learning_focus_month_title),
                count = null,
                expanded = monthExpanded,
                onToggle = { monthExpanded = !monthExpanded }
            )
            if (monthExpanded) {
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    monthRows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { (idx, cat) ->
                                val isCurrentWeek = (idx + 1) == weekNum
                                Surface(
                                    shape = MaterialTheme.shapes.small,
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
}

@Composable
private fun LibraryPhraseCard(
    phrase: Phrase,
    language: StudyLanguage,
    uiLanguage: String,
    speakingKey: String?,
    onListen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal), vertical = dimensionResource(R.dimen.spacing_medium)),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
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
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = BlockConstants.CARD_INNER_ALPHA),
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
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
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
            modifier = Modifier.size(40.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.learning_listen),
                modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
            )
        }
    }
}
