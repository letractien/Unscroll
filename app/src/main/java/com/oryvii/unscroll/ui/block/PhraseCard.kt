package com.oryvii.unscroll.ui.block

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

/** Trạng thái thẻ học do [BlockViewModel] giữ; chỉ hiển thị 1 ngôn ngữ duy nhất; [rating] = null khi chưa tự đánh giá. */
data class PhraseCardState(
    val phrase: Phrase,
    val language: StudyLanguage,
    val favorite: Boolean,
    val rating: Boolean? = null,
    /** How far the sentence is in the review schedule; decides whether the reading under the options is still shown. */
    val reviewStage: Int = 0,
    /** How often the sentence has been shown: the harder question forms take turns by it. */
    val seenCount: Int = 0,
    val daysUntilReview: Int = 0,
    /** The learner's pinyin switch: off = the reading is not shown under the sentence. */
    val showReading: Boolean = true
)

/**
 * Thẻ câu trên màn hình hết giờ: chỉ hiển thị 1 ngôn ngữ đang học, nghĩa, cách dùng, lưu và tự đánh giá.
 * Nút nghe nằm ngay cạnh câu.
 */
@Composable
fun PhraseCard(
    state: PhraseCardState,
    modifier: Modifier = Modifier,
    speakingKey: String?,
    onListen: (language: StudyLanguage) -> Unit,
    onToggleFavorite: () -> Unit
) {
    val phrase = state.phrase
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)
            ),
        shape = RoundedCornerShape(BlockConstants.CARD_CORNER_RADIUS.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: Level & Category badge + Save button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.phrase_card_label,
                                phrase.level(state.language).name,
                                phrase.category.title(LocalConfiguration.current.locales[0].language)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    SaveChip(
                        favorite = state.favorite,
                        onClick = onToggleFavorite
                    )
                }

                // Chỉ hiển thị duy nhất 1 ngôn ngữ đang học, tập trung cao độ
                LanguageSection(
                    phrase = phrase,
                    language = state.language,
                    playing = speakingKey == PhraseSpeaker.keyOf(phrase.text(state.language), state.language),
                    showReading = state.showReading,
                    onListen = { onListen(state.language) }
                )

                // Khối Nghĩa tiếng Việt & Cách dùng
                Surface(
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = localizedText(phrase.meaning, phrase.meaningTag),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Bottom status bar: automatically scheduled review interval from answer accuracy (no manual memory buttons)
            state.rating?.let { remembered ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (remembered) {
                        RatingResult(
                            text = pluralStringResource(
                                R.plurals.phrase_card_next_review,
                                state.daysUntilReview,
                                state.daysUntilReview
                            ),
                            remembered = true
                        )
                    } else {
                        RatingResult(
                            text = stringResource(R.string.phrase_card_again_result),
                            remembered = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * Khối hiển thị riêng biệt cho từng ngôn ngữ (tên ngôn ngữ, câu, phiên âm và nút phát âm).
 */
@Composable
private fun LanguageSection(
    phrase: Phrase,
    language: StudyLanguage,
    playing: Boolean,
    showReading: Boolean,
    onListen: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = localizedText(language.name, language.tag),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        localeList = LocaleList(language.tag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(3.dp))
                SentenceText(phrase = phrase, language = language, showReading = showReading)
            }
            FilledTonalIconButton(
                onClick = onListen,
                modifier = Modifier.size(34.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.phrase_card_listen),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SaveChip(favorite: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (favorite) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (favorite) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (favorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = null,
                tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(if (favorite) R.string.phrase_card_saved else R.string.phrase_card_save),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                color = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Câu kèm phiên âm. Gắn mã ngôn ngữ cho văn bản để chữ phồn thể dùng đúng kiểu chữ của ngôn ngữ học
 * thay vì theo ngôn ngữ giao diện của máy.
 */
@Composable
private fun SentenceText(phrase: Phrase, language: StudyLanguage, showReading: Boolean) {
    Text(
        text = localizedText(phrase.text(language), language.tag),
        style = MaterialTheme.typography.titleLarge.copy(
            localeList = LocaleList(language.tag)
        ),
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
    phrase.reading(language)?.takeIf { showReading }?.let { reading ->
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = reading,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun RatingResult(text: String, remembered: Boolean) {
    Surface(
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (remembered) Icons.Filled.CheckCircle else Icons.Filled.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
