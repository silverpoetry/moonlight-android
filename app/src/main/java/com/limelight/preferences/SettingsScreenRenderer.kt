package com.limelight.preferences

import android.content.Context
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.components.LocalBackdrop
import com.limelight.ui.compose.components.MiCategoryIcon
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MiSearch
import com.limelight.ui.compose.components.MiSectionTitle
import com.limelight.ui.compose.components.MoonlightScreen
import com.limelight.ui.compose.components.MoonlightStepSlider
import com.limelight.ui.compose.components.MoonlightSwitch
import com.limelight.ui.compose.components.performToggleHapticFeedback
import com.limelight.ui.compose.components.windowSizeDp
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.miuixGlassStyle
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.basic.VerticalDivider
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Lifecycle-bound Compose renderer for the settings surface.
 *
 * Settings policy, persistence, dependency evaluation, and mutations remain
 * owned by the existing settings domain. This class only renders immutable
 * [SettingsScreenState] snapshots and reports semantic user intents.
 */
class SettingsScreenRenderer(
    private val context: Context,
    private var listener: Listener?,
) {
    interface Listener {
        fun onBackRequested()
        fun onSectionRequested(sectionIndex: Int)
        fun onItemRequested(itemId: String)
        fun onSwitchChanged(itemId: String, checked: Boolean)
        fun onInlineChoiceChanged(itemId: String, value: String)
        fun onInlineSliderChanged(itemId: String, value: Int)
    }

    private data class RenderState(
        val screen: SettingsScreenState,
        val selectedSectionIndex: Int,
        val profileSummary: String,
    )

    private data class SearchResult(
        val sectionTitle: String,
        val row: SettingsScreenState.Row,
    )

    private data class SectionCluster(
        val group: SettingsPresentationCatalog.Group,
        val entries: List<IndexedValue<SettingsScreenState.Section>>,
    )

    private var renderState: RenderState? by mutableStateOf(null)
    private var searchQuery by mutableStateOf("")
    private var contentRestoreVersion by mutableIntStateOf(0)
    private var sectionRailRestoreVersion by mutableIntStateOf(0)
    private var pendingContentScroll = SettingsScrollPosition.START
    private var pendingSectionRailScroll = SettingsScrollPosition.START
    private var activeContentScroll: LazyListState? = null
    private var sectionRailScroll: LazyListState? = null
    private var composeView: ComposeView? = null
    private var destroyed = false

    fun createRootView(): View {
        composeView?.let { return it }
        return ComposeView(context).also { view ->
            composeView = view
            view.setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
            )
            view.setContent {
                MoonlightThemeFromSettings {
                    renderState?.let { state ->
                        MoonlightPageRoot { SettingsSurface(state, embedded = false) }
                    }
                }
            }
        }
    }

    fun setContent(
        state: SettingsScreenState,
        selectedSectionIndex: Int,
        profileSummary: CharSequence?,
    ) {
        if (destroyed) return
        renderState = RenderState(
            screen = state,
            selectedSectionIndex = selectedSectionIndex,
            profileSummary = profileSummary?.toString().orEmpty(),
        )
    }

    fun renderWideSelection(): Boolean {
        if (destroyed || !willUseWideLayout() || renderState == null) {
            return false
        }
        return true
    }

    fun hasContent(): Boolean = !destroyed && renderState != null

    fun isWideLayout(): Boolean = willUseWideLayout()

    fun willUseWideLayout(): Boolean =
        context.resources.configuration.screenWidthDp >= WIDE_LAYOUT_MIN_WIDTH_DP

    fun getSelectedSectionIndex(): Int =
        renderState?.selectedSectionIndex ?: FEATURED_SECTION_INDEX

    fun captureScrollPosition(): SettingsScrollPosition? =
        activeContentScroll?.toScrollPosition()

    fun captureSectionListScrollPosition(): SettingsScrollPosition? =
        sectionRailScroll?.toScrollPosition()

    fun restoreScrollPosition(position: SettingsScrollPosition?) {
        pendingContentScroll = position ?: return
        contentRestoreVersion++
    }

    /** Selects the next page's scroll before Compose observes its page key. */
    fun prepareContentScroll(position: SettingsScrollPosition) {
        pendingContentScroll = position
    }

    fun restoreSectionListScrollPosition(position: SettingsScrollPosition?) {
        pendingSectionRailScroll = position ?: return
        sectionRailRestoreVersion++
    }

    fun prepareSectionListScroll(position: SettingsScrollPosition) {
        pendingSectionRailScroll = position
    }

    fun updateState(
        updatedState: SettingsScreenState,
        updatedProfileSummary: CharSequence?,
    ) {
        val current = renderState ?: return
        if (destroyed) return
        renderState = current.copy(
            screen = updatedState,
            profileSummary = updatedProfileSummary?.toString().orEmpty(),
        )
    }

    /** Insets are owned by the active Scaffold and BaseActivity edge-to-edge. */
    fun applyWindowPadding() = Unit

    /** A UI event can outlive the composition that bound it. Resolve the owner at dispatch time. */
    internal fun switchAction(itemId: String): (Boolean) -> Unit = { checked ->
        listener?.onSwitchChanged(itemId, checked)
    }

    fun destroy() {
        destroyed = true
        listener = null
        renderState = null
        activeContentScroll = null
        sectionRailScroll = null
        composeView?.disposeComposition()
        composeView = null
    }

    @Composable
    internal fun EmbeddedSettings() {
        renderState?.let { SettingsSurface(it, embedded = true) }
    }

    @Composable
    private fun SettingsSurface(state: RenderState, embedded: Boolean) {
        if (useMiuix) {
            MiSettingsSurface(state, embedded)
        } else if (willUseWideLayout()) {
            WideSettingsSurface(state, embedded)
        } else {
            CompactSettingsSurface(state, embedded)
        }
    }

    @Composable
    private fun MiSettingsSurface(state: RenderState, embedded: Boolean) {
        val windowWidth = windowSizeDp().width
        val wide = willUseWideLayout()
        val section = state.screen.sections.getOrNull(state.selectedSectionIndex)
        val pageKey = section?.id ?: ROOT_PAGE_KEY
        val list = remember(pageKey) {
            LazyListState(pendingContentScroll.itemIndex, pendingContentScroll.itemOffset)
        }
        BindContentScroll(pageKey, list)
        val back: (() -> Unit)? = if (embedded) null else { { listener?.onBackRequested() } }
        val root = stringResource(R.string.settings_title)
        val title = section?.title?.toString() ?: if (wide) stringResource(R.string.settings_featured_settings) else root
        val detail: @Composable () -> Unit = {
            MiPage(title, list.canScrollBackward, onBack = if (wide) null else back,
                fixedTitle = wide, gutter = if (wide) (windowWidth * .044f).coerceIn(24.dp, 64.dp) else 12.dp) { modifier, padding ->
                val reveal = remember(pageKey) { Animatable(if (wide) 0f else 1f) }
                LaunchedEffect(reveal) { reveal.animateTo(1f, GlassMotion.navShowHide()) }
                LazyColumn(
                    state = list,
                    modifier = modifier.imePadding().graphicsLayer {
                        alpha = reveal.value
                        translationY = 8.dp.toPx() * (1f - reveal.value)
                    }.testTag(section?.let { SECTION_TEST_TAG_PREFIX + it.id } ?: ROOT_TEST_TAG),
                    contentPadding = padding,
                    overscrollEffect = null,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (section == null) settingsRootItems(state, includeSectionCards = !wide, mi = true)
                    else settingsSectionItems(section)
                }
            }
        }
        if (!wide) {
            detail()
            return
        }
        val rail = remember { LazyListState(pendingSectionRailScroll.itemIndex, pendingSectionRailScroll.itemOffset) }
        SideEffect { sectionRailScroll = rail }
        LaunchedEffect(sectionRailRestoreVersion) {
            rail.scrollToItem(pendingSectionRailScroll.itemIndex, pendingSectionRailScroll.itemOffset)
        }
        Row(Modifier.fillMaxSize()) {
            val width = (windowWidth * .35f).coerceIn(270.dp, 432.dp)
            Box(Modifier.width(width)) {
                MiPage(root, rail.canScrollBackward, back) { modifier, padding ->
                    SettingsSectionRail(state, rail, modifier.imePadding(), padding)
                }
            }
            VerticalDivider(color = MiuixTheme.colorScheme.onSurface.copy(alpha = .1f))
            Box(Modifier.weight(1f)) { detail() }
        }
    }

    @Composable
    private fun CompactSettingsSurface(state: RenderState, embedded: Boolean) {
        val section = state.screen.sections.getOrNull(state.selectedSectionIndex)
        val title = section?.title?.toString()
            ?: stringResource(R.string.settings_title)
        MoonlightScreen(
            title = title,
            onBack = if (embedded) null else { { listener?.onBackRequested() } },
            collapsible = true,
        ) { padding ->
            val pageKey = section?.id ?: ROOT_PAGE_KEY
            val scrollState = remember(pageKey) {
                LazyListState(
                    pendingContentScroll.itemIndex,
                    pendingContentScroll.itemOffset,
                )
            }
            BindContentScroll(pageKey, scrollState)
            LazyColumn(
                state = scrollState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .testTag(
                        section?.let { SECTION_TEST_TAG_PREFIX + it.id }
                            ?: ROOT_TEST_TAG,
                    ),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    top = 12.dp,
                    end = 20.dp,
                    bottom = 32.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (section == null) {
                    settingsRootItems(
                        state = state,
                        includeSectionCards = true,
                    )
                } else {
                    settingsSectionItems(section)
                }
            }
        }
    }

    @Composable
    private fun WideSettingsSurface(state: RenderState, embedded: Boolean) {
        MoonlightScreen(
            title = stringResource(R.string.settings_title),
            onBack = if (embedded) null else { { listener?.onBackRequested() } },
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                val railState = remember {
                    LazyListState(
                        pendingSectionRailScroll.itemIndex,
                        pendingSectionRailScroll.itemOffset,
                    )
                }
                SideEffect { sectionRailScroll = railState }
                LaunchedEffect(sectionRailRestoreVersion) {
                    railState.scrollToItem(
                        pendingSectionRailScroll.itemIndex,
                        pendingSectionRailScroll.itemOffset,
                    )
                }
                SettingsSectionRail(
                    state = state,
                    listState = railState,
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight(),
                )

                val section = state.screen.sections
                    .getOrNull(state.selectedSectionIndex)
                val pageKey = section?.id ?: ROOT_PAGE_KEY
                val contentState = remember(pageKey) {
                    LazyListState(
                        pendingContentScroll.itemIndex,
                        pendingContentScroll.itemOffset,
                    )
                }
                BindContentScroll(pageKey, contentState)
                LazyColumn(
                    state = contentState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag(
                            section?.let { SECTION_TEST_TAG_PREFIX + it.id }
                                ?: ROOT_TEST_TAG,
                        ),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (section == null) {
                        settingsRootItems(
                            state = state,
                            includeSectionCards = false,
                        )
                    } else {
                        settingsSectionItems(section)
                    }
                }
            }
        }
    }

    @Composable
    private fun BindContentScroll(
        pageKey: String,
        scrollState: LazyListState,
    ) {
        SideEffect { activeContentScroll = scrollState }
        LaunchedEffect(pageKey, contentRestoreVersion) {
            scrollState.scrollToItem(
                pendingContentScroll.itemIndex,
                pendingContentScroll.itemOffset,
            )
        }
    }

    private fun LazyListState.toScrollPosition(): SettingsScrollPosition =
        SettingsScrollPosition.of(
            firstVisibleItemIndex,
            firstVisibleItemScrollOffset,
        )

    private fun LazyListScope.settingsRootItems(
        state: RenderState,
        includeSectionCards: Boolean,
        mi: Boolean = false,
    ) {
        if (!mi && state.profileSummary.isNotEmpty()) {
            item(key = "root:profile") {
                SettingsContentContainer {
                    ProfileSummary(state)
                }
            }
        }
        if (!mi || includeSectionCards) item(key = "root:search") {
            SettingsContentContainer {
                SettingsSearchField()
            }
        }
        if ((!mi || includeSectionCards) && searchQuery.isNotBlank()) {
            item(key = "root:search-results") {
                SettingsContentContainer {
                    SettingsSearchResults(state)
                }
            }
            return
        }

        state.screen.featuredGroups.forEachIndexed { index, group ->
            item(key = "featured:${group.id}") {
                SettingsGroup(
                    group = group,
                    compact = true,
                    showIcons = true,
                    modifier = Modifier.settingsContent(
                        testTag = if (index == 0) FEATURED_TEST_TAG else null,
                    ),
                )
            }
        }

        if (!includeSectionCards) {
            return
        }
        sectionClusters(state).forEach { cluster ->
            item(key = "sections:${cluster.group.id}") {
                SectionNavigationGroup(
                    titleRes = cluster.group.titleRes,
                    entries = cluster.entries,
                    selectedSectionIndex = FEATURED_SECTION_INDEX,
                    modifier = Modifier.settingsContent(),
                )
            }
        }
    }

    private fun LazyListScope.settingsSectionItems(
        section: SettingsScreenState.Section,
    ) {
        if (section.id == "section_app_appearance") {
            item(key = "interface") { SettingsContentContainer { InterfaceOptions() } }
        }
        section.groups.forEach { group ->
            item(key = "section:${section.id}:${group.id}") {
                SettingsGroup(
                    group = group,
                    compact = false,
                    showIcons = false,
                    modifier = Modifier.settingsContent(),
                )
            }
        }
    }

    @Composable
    private fun SettingsContentContainer(content: @Composable () -> Unit) {
        Box(modifier = Modifier.settingsContent()) {
            content()
        }
    }

    private fun Modifier.settingsContent(testTag: String? = null): Modifier =
        this
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .then(
                if (testTag == null) Modifier else Modifier.testTag(testTag),
            )

    @Composable
    private fun ProfileSummary(state: RenderState) {
        if (state.profileSummary.isNotEmpty()) {
            Text(
                text = state.profileSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }

    @Composable
    private fun SettingsSearchField() {
        if (useMiuix) {
            MiSearch(searchQuery, stringResource(R.string.settings_search_hint)) { searchQuery = it }
            return
        }
        TextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_m3_search),
                    contentDescription = null,
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_m3_close),
                            contentDescription = stringResource(R.string.settings_search_clear),
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        )
    }

    @Composable
    private fun PreferenceGroup(content: @Composable ColumnScope.() -> Unit) {
        if (useMiuix) {
            MiCard(Modifier.fillMaxWidth(), content = content)
        } else Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            content = content,
        )
    }

    @Composable
    private fun SettingsSearchResults(state: RenderState) {
        val query = searchQuery.trim()
        val results = remember(state.screen, query) {
            state.screen.sections.flatMap { section ->
                section.rows.map { row -> SearchResult(section.title.toString(), row) }
            }.distinctBy { result -> result.row.id }
                .filter { result ->
                    result.sectionTitle.contains(query, ignoreCase = true) ||
                        result.row.title.toString().contains(query, ignoreCase = true) ||
                        result.row.summary?.toString()?.contains(query, ignoreCase = true) == true ||
                        result.row.valueText?.toString()?.contains(query, ignoreCase = true) == true
                }
        }
        Column(verticalArrangement = Arrangement.spacedBy(if (useMiuix) 6.dp else 8.dp)) {
            if (useMiuix) {
                MiSectionTitle(stringResource(R.string.settings_search_results))
            } else Text(
                text = stringResource(R.string.settings_search_results),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            val styleMatch = listOf(R.string.interface_style, R.string.interface_scale, R.string.floating_navigation,
                R.string.navigation_blur, R.string.nav_appearance).map { stringResource(it) }
                .plus(listOf("Miuix", "Material 3")).any {
                    it.filterNot(Char::isWhitespace).contains(query.filterNot(Char::isWhitespace), ignoreCase = true)
                }
            if (styleMatch) InterfaceOptions()
            if (results.isEmpty() && !styleMatch) {
                PreferenceGroup {
                    Text(
                        text = stringResource(R.string.settings_search_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else if (results.isNotEmpty()) {
                PreferenceGroup {
                    results.forEachIndexed { index, result ->
                        SettingsRow(
                            row = result.row,
                            compact = false,
                            showIcon = !useMiuix,
                            contextLabel = result.sectionTitle,
                        )
                        if (!useMiuix && index != results.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 64.dp, end = 20.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun sectionClusters(
        state: RenderState,
    ): List<SectionCluster> {
        val indexedSections = state.screen.sections.withIndex().toList()
        val clusters = indexedSections.groupBy { indexed ->
            SettingsPresentationCatalog.forSection(indexed.value.id).id
        }
        return clusters.values.map { entries ->
            SectionCluster(
                group = SettingsPresentationCatalog.forSection(
                    entries.first().value.id,
                ),
                entries = entries,
            )
        }
    }

    @Composable
    private fun SettingsSectionRail(
        state: RenderState,
        listState: LazyListState,
        modifier: Modifier,
        padding: PaddingValues = PaddingValues(0.dp),
    ) {
        val mi = useMiuix
        LazyColumn(
            state = listState,
            contentPadding = padding,
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(if (mi) 12.dp else 18.dp),
        ) {
            if (mi) {
                item(key = "rail:search") { SettingsSearchField() }
                if (searchQuery.isNotBlank()) {
                    item(key = "rail:results") { SettingsSearchResults(state) }
                    return@LazyColumn
                }
            }
            item(key = "rail:featured") {
                PreferenceGroup {
                    SectionNavigationRow(
                        title = stringResource(R.string.settings_featured_settings),
                        supportingText = state.profileSummary,
                        iconRes = R.drawable.ic_m3_tune,
                        selected = state.selectedSectionIndex == FEATURED_SECTION_INDEX,
                        onClick = {
                            listener?.onSectionRequested(FEATURED_SECTION_INDEX)
                        },
                    )
                }
            }
            sectionClusters(state).forEach { cluster ->
                item(key = "rail:${cluster.group.id}") {
                    SectionNavigationGroup(
                        titleRes = cluster.group.titleRes,
                        entries = cluster.entries,
                        selectedSectionIndex = state.selectedSectionIndex,
                    )
                }
            }
        }
    }

    @Composable
    private fun SettingsGroup(
        group: SettingsScreenState.Group,
        compact: Boolean,
        showIcons: Boolean,
        modifier: Modifier = Modifier,
    ) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(if (useMiuix) 6.dp else 8.dp),
        ) {
            if (useMiuix) {
                MiSectionTitle(stringResource(group.titleRes))
            } else Text(
                text = stringResource(group.titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            SettingsItemGroup(group.rows, compact, showIcons)
        }
    }

    @Composable
    private fun SettingsItemGroup(
        rows: List<SettingsScreenState.Row>,
        compact: Boolean,
        showIcons: Boolean,
    ) {
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_no_items),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
            return
        }
        if (useMiuix) {
            MiCard(Modifier.fillMaxWidth()) {
                rows.forEach { SettingsRow(it, compact, showIcons) }
            }
            return
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            rows.forEachIndexed { index, row ->
                SettingsRow(row, compact, showIcons)
                if (index != rows.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(
                            start = if (showIcons) 64.dp else 20.dp,
                            end = 20.dp,
                        ),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }

    @Composable
    private fun SettingsRow(
        row: SettingsScreenState.Row,
        compact: Boolean,
        showIcon: Boolean,
        contextLabel: String? = null,
    ) {
        if (useMiuix) {
            MiSettingsRow(row, compact, showIcon, contextLabel)
            return
        }
        val haptics = LocalHapticFeedback.current
        val enabledModifier = if (row.isEnabled) Modifier else Modifier.alpha(0.45f)
        val hasInlineEditor = row.hasInlineChoices() ||
            (row.hasNumericSlider() && !compact)
        if (hasInlineEditor) {
            InlineSettingsRow(
                row = row,
                compact = compact,
                showIcon = showIcon,
                modifier = enabledModifier,
            )
            return
        }
        val supportingText = when {
            compact && row.hasSwitchControl() -> stringResource(
                if (row.isChecked) {
                    R.string.settings_value_enabled
                } else {
                    R.string.settings_value_disabled
                },
            )
            compact -> row.valueText?.toString()
            row.hasSwitchControl() -> row.summary?.toString()
            row.hasValueControl() -> row.valueText?.toString()
                ?: row.summary?.toString()
            else -> row.summary?.toString()
        }
        val displayedSupportingText = listOfNotNull(contextLabel, supportingText)
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }
        Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Text(
                    text = row.title.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = displayedSupportingText?.let { supporting ->
                {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            leadingContent = if (showIcon && row.iconRes != 0) {
                {
                    Icon(
                        painter = painterResource(row.iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            } else {
                null
            },
            trailingContent = {
                if (row.hasSwitchControl()) {
                    MoonlightSwitch(
                        checked = row.isChecked,
                        onCheckedChange = switchAction(row.id),
                        enabled = row.isEnabled,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_m3_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ROW_TEST_TAG_PREFIX + row.id)
                .then(enabledModifier)
                .clickable(
                    enabled = row.isEnabled,
                ) {
                    if (row.hasSwitchControl()) {
                        val checked = !row.isChecked
                        haptics.performToggleHapticFeedback(checked)
                        switchAction(row.id)(checked)
                    } else {
                        listener?.onItemRequested(row.id)
                    }
                }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        }
    }

    @Composable
    private fun MiSettingsRow(
        row: SettingsScreenState.Row, compact: Boolean, showIcon: Boolean, contextLabel: String?,
    ) {
        val title = row.title.toString().trim()
        val tag = Modifier.testTag(ROW_TEST_TAG_PREFIX + row.id)
        val icon: (@Composable () -> Unit)? = if (showIcon && row.iconRes != 0) {
            { MiCategoryIcon(row.iconRes, shortcut = true) }
        } else null
        val value = row.valueText?.toString()?.trim()?.takeIf { row.hasValueControl() && it.isNotEmpty() }
        val summary = contextLabel ?: row.summary?.toString()?.trim()?.takeUnless {
            compact || it.isBlank() || it == value || it == title
        }
        when {
            row.hasSwitchControl() -> MiSwitchRow(
                title = title, summary = summary, startAction = icon, modifier = tag,
                checked = row.isChecked, enabled = row.isEnabled, onCheckedChange = switchAction(row.id),
            )
            row.hasNumericSlider() && !compact -> {
                val range = row.sliderMinimum.toFloat()..row.sliderMaximum.toFloat()
                val step = row.sliderStep.coerceAtLeast(1)
                var position by remember(row.id, row.sliderValue) { mutableFloatStateOf(row.sliderValue.toFloat()) }
                SliderPreference(
                    title = title, summary = summary, startAction = icon, modifier = tag,
                    value = position, valueRange = range, valueText = value, enabled = row.isEnabled,
                    steps = ((row.sliderMaximum - row.sliderMinimum) / step - 1).coerceAtLeast(0),
                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                    onValueChange = { candidate ->
                        val index = ((candidate - row.sliderMinimum) / step).roundToInt()
                        val next = (row.sliderMinimum + index * step).coerceIn(row.sliderMinimum, row.sliderMaximum)
                        if (next != position.toInt()) {
                            position = next.toFloat()
                            listener?.onInlineSliderChanged(row.id, next)
                        }
                    },
                )
            }
            row.hasInlineChoices() -> GlassDropdownPreference(
                title = title, summary = summary, startAction = icon, modifier = tag,
                enabled = row.isEnabled, backdrop = LocalBackdrop.current,
                visuals = GlassPopupDefaults.visuals(style = miuixGlassStyle),
                items = row.inlineChoices.map { it.label.toString().trim() },
                selectedIndex = row.inlineChoices.indexOfFirst { it.value == row.selectedChoiceValue }.coerceAtLeast(0),
                onSelectedIndexChange = { index ->
                    val choice = row.inlineChoices[index]
                    if (choice.value != row.selectedChoiceValue) listener?.onInlineChoiceChanged(row.id, choice.value)
                },
            )
            value == null -> ArrowPreference(
                title = title, summary = summary, startAction = icon, modifier = tag, enabled = row.isEnabled,
                onClick = { listener?.onItemRequested(row.id) },
            )
            else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Reserve the Miuix row insets, optional tile and arrow. BasicComponent
                // caps the end action at 60% of the space remaining after the leading icon.
                val measurer = rememberTextMeasurer()
                val styles = MiuixTheme.textStyles
                val titleWidth = measurer.measure(title, styles.headline1.copy(fontWeight = FontWeight.Medium)).size.width
                val valueWidth = measurer.measure(value, styles.body2).size.width
                val density = LocalDensity.current
                val reserved = if (icon == null) 40.dp else 82.dp
                val available = constraints.maxWidth - with(density) { reserved.roundToPx() }
                val endWidth = valueWidth + with(density) { 18.dp.roundToPx() }
                val inline = '\n' !in value && endWidth <= available * 6 / 10 && titleWidth + endWidth <= available
                ArrowPreference(
                    title = title, startAction = icon, modifier = tag, enabled = row.isEnabled,
                    summary = if (inline) summary else listOfNotNull(summary, value).joinToString("\n"),
                    endActions = {
                        if (inline) MiText(value, style = styles.body2,
                            color = if (row.isEnabled) MiuixTheme.colorScheme.onSurfaceVariantActions
                                else MiuixTheme.colorScheme.disabledOnSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                    },
                    onClick = { listener?.onItemRequested(row.id) },
                )
            }
        }
    }

    @Composable
    private fun InlineSettingsRow(
        row: SettingsScreenState.Row,
        compact: Boolean,
        showIcon: Boolean,
        modifier: Modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ROW_TEST_TAG_PREFIX + row.id)
                .then(modifier)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showIcon && row.iconRes != 0) {
                    Icon(
                        painter = painterResource(row.iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = row.title.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = if (showIcon && row.iconRes != 0) 20.dp else 0.dp),
                )
                if (row.hasNumericSlider() && !compact) {
                    row.valueText?.let { value ->
                        Text(
                            text = value.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(
                    start = if (showIcon && row.iconRes != 0) 44.dp else 0.dp,
                ),
            ) {
                when {
                    row.hasDiscreteSlider() ->
                        InlineDiscreteSlider(row)
                    row.hasInlineChoices() -> InlineChoiceSegments(row)
                    row.hasNumericSlider() && !compact ->
                        InlineNumericSlider(row)
                }
            }
        }
    }

    @Composable
    private fun InlineChoiceSegments(row: SettingsScreenState.Row) {
        val haptics = LocalHapticFeedback.current
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            row.inlineChoices.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice.value == row.selectedChoiceValue,
                    onClick = {
                        if (choice.value != row.selectedChoiceValue) {
                            haptics.performHapticFeedback(
                                HapticFeedbackType.SegmentTick,
                            )
                            listener?.onInlineChoiceChanged(row.id, choice.value)
                        }
                    },
                    enabled = row.isEnabled,
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = row.inlineChoices.size,
                    ),
                    label = {
                        Text(
                            text = choice.label.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun InlineDiscreteSlider(row: SettingsScreenState.Row) {
        val selectedIndex = row.inlineChoices.indexOfFirst {
            it.value == row.selectedChoiceValue
        }.coerceAtLeast(0)
        var sliderPosition by remember(row.id, row.selectedChoiceValue) {
            mutableFloatStateOf(selectedIndex.toFloat())
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MoonlightStepSlider(
                enabled = row.isEnabled,
                value = sliderPosition,
                onValueChange = {
                    it.roundToInt().coerceIn(0, row.inlineChoices.lastIndex).toFloat()
                },
                valueRange = 0f..row.inlineChoices.lastIndex.toFloat(),
                steps = (row.inlineChoices.size - 2).coerceAtLeast(0),
                modifier = Modifier.fillMaxWidth().height(40.dp),
                onEffectiveValueChanged = { effective ->
                    val index = effective.roundToInt()
                        .coerceIn(0, row.inlineChoices.lastIndex)
                    sliderPosition = index.toFloat()
                    listener?.onInlineChoiceChanged(
                        row.id,
                        row.inlineChoices[index].value,
                    )
                },
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                row.inlineChoices.forEach { choice ->
                    Text(
                        text = choice.label.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (choice.value == row.selectedChoiceValue) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun InlineNumericSlider(row: SettingsScreenState.Row) {
        var sliderValue by remember(row.id, row.sliderValue) {
            mutableFloatStateOf(row.sliderValue.toFloat())
        }
        MoonlightStepSlider(
            enabled = row.isEnabled,
            value = sliderValue,
            onValueChange = { raw ->
                val stepped = ((raw.roundToInt() - row.sliderMinimum) /
                    row.sliderStep) * row.sliderStep + row.sliderMinimum
                stepped.coerceIn(row.sliderMinimum, row.sliderMaximum).toFloat()
            },
            valueRange = row.sliderMinimum.toFloat()..row.sliderMaximum.toFloat(),
            onEffectiveValueChanged = { effective ->
                val value = effective.roundToInt()
                    .coerceIn(row.sliderMinimum, row.sliderMaximum)
                sliderValue = value.toFloat()
                listener?.onInlineSliderChanged(row.id, value)
            },
            modifier = Modifier.fillMaxWidth().height(40.dp),
        )
    }

    @Composable
    private fun SectionNavigationGroup(
        titleRes: Int,
        entries: List<IndexedValue<SettingsScreenState.Section>>,
        selectedSectionIndex: Int,
        modifier: Modifier = Modifier,
    ) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(if (useMiuix) 6.dp else 8.dp),
        ) {
            if (useMiuix) MiSectionTitle(stringResource(titleRes)) else Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            PreferenceGroup {
                entries.forEachIndexed { position, indexed ->
                    SectionNavigationRow(
                        title = indexed.value.title.toString(),
                        supportingText = SettingsPresentationCatalog.summaryForSection(indexed.value.id)
                            .takeIf { it != 0 }?.let { stringResource(it) }.orEmpty(),
                        iconRes = indexed.value.iconRes,
                        selected = indexed.index == selectedSectionIndex,
                        testTag = SECTION_CARD_TEST_TAG_PREFIX + indexed.value.id,
                        onClick = { listener?.onSectionRequested(indexed.index) },
                    )
                    if (!useMiuix && position != entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 64.dp, end = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SectionNavigationRow(
        title: String,
        supportingText: String,
        iconRes: Int,
        selected: Boolean,
        testTag: String? = null,
        onClick: () -> Unit,
    ) {
        if (useMiuix) {
            val icon: (@Composable () -> Unit)? = if (iconRes == 0) null else {
                { MiCategoryIcon(iconRes) }
            }
            val row = Modifier.fillMaxWidth().then(if (testTag == null) Modifier else Modifier.testTag(testTag))
            if (willUseWideLayout()) {
                val colors = MiuixTheme.colorScheme
                val highlight by androidx.compose.animation.animateColorAsState(
                    if (selected) colors.onSurface.copy(alpha = .055f) else Color.Transparent,
                    animationSpec = GlassMotion.default(), label = "category",
                )
                BasicComponent(
                    title = title.trim(), startAction = icon, modifier = row.background(highlight),
                    titleColor = BasicComponentDefaults.titleColor(if (selected) colors.primary else colors.onSurface),
                    summary = supportingText.trim().takeIf { iconRes == R.drawable.ic_m3_tune && it.isNotBlank() },
                    onClick = onClick,
                )
            } else {
                ArrowPreference(
                    title = title.trim(), startAction = icon, modifier = row,
                    summary = supportingText.trim().takeIf { it.isNotEmpty() && it != title.trim() },
                    onClick = onClick,
                )
            }
            return
        }
        ListItem(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (testTag == null) Modifier else Modifier.testTag(testTag))
                .clickable(onClick = onClick),
            headlineContent = { Text(title) },
            supportingContent = {
                Text(
                    text = supportingText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingContent = {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            },
            trailingContent = {
                Icon(
                    painter = painterResource(R.drawable.ic_m3_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            colors = ListItemDefaults.colors(
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                },
            ),
        )
    }

    companion object {
        const val FEATURED_SECTION_INDEX = -1
        private const val WIDE_LAYOUT_MIN_WIDTH_DP = 720
        private const val ROOT_PAGE_KEY = "featured"
        const val ROOT_TEST_TAG = "settings:root"
        const val FEATURED_TEST_TAG = "settings:featured"
        const val SECTION_TEST_TAG_PREFIX = "settings:page:"
        const val SECTION_CARD_TEST_TAG_PREFIX = "settings:section:"
        const val ROW_TEST_TAG_PREFIX = "settings:row:"
    }
}
