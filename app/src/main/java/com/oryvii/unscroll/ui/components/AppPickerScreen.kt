package com.oryvii.unscroll.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.oryvii.unscroll.data.InstalledApp

import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import com.oryvii.unscroll.R
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import java.util.Locale


/** Shared search, grouping and app rows for scheduled limits and earned-time rules. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AppPickerScreen(
    title: String,
    apps: List<InstalledApp>,
    selectedPackages: Set<String>,
    isLoading: Boolean,
    onNavigateBack: () -> Unit,
    onToggle: (InstalledApp, Boolean) -> Unit,
    onAppClick: (InstalledApp) -> Unit,
    singleSelection: Boolean = false,
    onDone: (() -> Unit)? = null,
    header: @Composable () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val grouped = remember(apps, query) { groupPickerApps(apps, query) }
    val listState = rememberLazyListState()
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back_content_description))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (onDone != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = dimensionResource(R.dimen.spacing_normal))
                        .padding(
                            top = dimensionResource(R.dimen.spacing_small),
                            bottom = dimensionResource(R.dimen.spacing_normal)
                        )
                ) {
                    Button(
                        onClick = onDone,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(dimensionResource(R.dimen.button_height_large)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
                    ) {
                        Text(
                            text = stringResource(R.string.done_with_count, selectedPackages.size),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary) },
                trailingIcon = if (query.isNotEmpty()) ({
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, stringResource(R.string.clear_search))
                    }
                }) else null,
                singleLine = true, shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus(); keyboard?.hide() }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            )
            if (isLoading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            } else LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
                item(key = "header", contentType = "header") { header() }
                if (grouped.isEmpty()) item(key = "empty", contentType = "empty") {
                    Text(stringResource(R.string.no_matching_apps), modifier = Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                grouped.forEach { (letter, group) ->
                    stickyHeader(key = "letter:$letter", contentType = "sticky_letter") {
                        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                            .padding(horizontal = 24.dp, vertical = 12.dp)) {
                            Text(letter, style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    items(group, key = { it.packageName }, contentType = { "app_card" }) { app ->
                        AppPickerRow(app, app.packageName in selectedPackages,
                            onToggle = { focusManager.clearFocus(); keyboard?.hide(); onToggle(app, it) },
                            onClick = { focusManager.clearFocus(); keyboard?.hide(); onAppClick(app) }, singleSelection = singleSelection)
                    }
                }
            }
        }
    }
}

private fun groupPickerApps(apps: List<InstalledApp>, query: String): Map<String, List<InstalledApp>> =
    apps.asSequence().filter { it.label.contains(query.trim(), ignoreCase = true) }
        .distinctBy { it.packageName }
        .sortedWith(compareBy<InstalledApp> { it.label.lowercase(Locale.ROOT) }.thenBy { it.packageName })
        .groupBy { app -> app.label.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#" }

@Composable
private fun AppPickerRow(
    app: InstalledApp,
    isSelected: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    singleSelection: Boolean
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    // Optimization: Animating state but we will read it only in draw phase
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = tween(120),
        label = "card_scale"
    )
    
    val selectedColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    val unselectedColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    val cardCornerRadius = dimensionResource(R.dimen.corner_radius_large)
    val iconCornerRadius = dimensionResource(R.dimen.corner_radius_small)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .graphicsLayer {
                // Reading scaleState.value HERE skips Recomposition, only Redraws the graphics layer
                val scale = scaleState.value
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(cardCornerRadius)
                clip = true
            }
            .drawBehind {
                // Optimization: Draw background directly to canvas, faster than .background() 
                drawRoundRect(
                    color = if (isSelected) selectedColor else unselectedColor,
                    cornerRadius = CornerRadius(cardCornerRadius.toPx())
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                packageName = app.packageName,
                contentDescription = null,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(iconCornerRadius))
            )

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = app.label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (singleSelection) RadioButton(selected = isSelected, onClick = onClick)
            else Switch(
                checked = isSelected,
                onCheckedChange = onToggle,
                // The row has its own click action (open settings), so the switch is a separate TalkBack node.
                modifier = Modifier.semantics { contentDescription = app.label },
                interactionSource = remember { MutableInteractionSource() }
            )
        }
    }
}
