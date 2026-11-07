package com.oryvii.unscroll.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle

/**
 * Text tagged with its own language (BCP 47). A paragraph-level locale only picks the font and glyph
 * variant; the span is what the accessibility tree carries, so TalkBack reads the text with a voice
 * for [languageTag] instead of the voice of the device language.
 */
fun localizedText(text: String, languageTag: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(localeList = LocaleList(languageTag))) { append(text) }
}
