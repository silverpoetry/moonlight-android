package com.limelight.ui.compose.settings

import android.app.Activity
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.settings.stream.CustomResolution
import com.limelight.ui.compose.components.MiDialogButtons
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.components.MoonlightDialogSurface
import com.limelight.ui.compose.components.MoonlightStepSlider
import com.limelight.ui.compose.components.PageModal
import com.limelight.ui.compose.components.PageOverlays
import com.limelight.ui.compose.components.showWithMoonlightStyle
import com.limelight.ui.compose.components.windowSizeDp
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.IconButton as MiIconButton
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.preference.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Creates lifecycle-bound editors for settings values. */
class SettingsValueEditors(private val activity: Activity) {
    fun interface ListSelectionListener {
        fun onSelected(value: String)
    }

    fun interface IntegerSelectionListener {
        fun onSelected(value: Int)
    }

    fun interface IntegerFormatter {
        fun format(value: Int): CharSequence
    }

    fun interface IntegerNormalizer {
        fun normalize(value: Int): Int
    }

    fun interface TextSubmissionListener {
        /** Returns a validation error, or null when the dialog may close. */
        fun onSubmitted(value: String): CharSequence?
    }

    fun interface TextRemovalListener {
        fun onRemoved(value: String)
    }

    fun interface MultiSelectionListener {
        fun onSelected(values: Array<String>)
    }

    fun showList(
        title: CharSequence,
        entries: Array<CharSequence>,
        values: Array<CharSequence>,
        currentValue: String,
        listener: ListSelectionListener,
    ): PageModal = showDialog(title) { dialog ->
        val haptics = LocalHapticFeedback.current
        SettingsDialogCard(title = title) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false).heightIn(max = 520.dp)
                    .then(if (useMiuix) Modifier.scrollEndHaptic() else Modifier)
                    .verticalScroll(rememberScrollState()),
            ) {
                entries.indices.forEach { index ->
                    val value = values[index].toString()
                    if (useMiuix) {
                        MiChoice(entries[index].toString(), value == currentValue, onClick = {
                            if (dialog.isShowing()) {
                                dialog.dismiss()
                                listener.onSelected(value)
                            }
                        })
                    } else ListItem(
                        headlineContent = { Text(entries[index].toString()) },
                        leadingContent = {
                            RadioButton(selected = value == currentValue, onClick = null)
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = ComposeColor.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (value != currentValue) {
                                    haptics.performHapticFeedback(
                                        HapticFeedbackType.SegmentTick,
                                    )
                                }
                                listener.onSelected(value)
                                dialog.dismiss()
                            },
                    )
                }
            }
        }
    }

    fun showMultiChoice(
        title: CharSequence,
        entries: Array<CharSequence>,
        summaries: Array<CharSequence>,
        values: Array<String>,
        listener: MultiSelectionListener,
    ): PageModal {
        require(entries.size == summaries.size && entries.size == values.size)
        return showDialog(title) { dialog ->
            val haptics = LocalHapticFeedback.current
            val selected = remember(values) {
                mutableStateListOf<String>().apply { addAll(values) }
            }
            SettingsDialogCard(title = title) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false).heightIn(max = 520.dp)
                        .then(if (useMiuix) Modifier.scrollEndHaptic() else Modifier)
                        .verticalScroll(rememberScrollState()),
                ) {
                    entries.indices.forEach { index ->
                        val value = values[index]
                        if (useMiuix) {
                            CheckboxPreference(
                                title = entries[index].toString().trim(), summary = summaries[index].toString().trim(),
                                checked = value in selected, checkboxLocation = CheckboxLocation.End,
                                insideMargin = choiceSpacing,
                                onCheckedChange = { checked ->
                                    if (checked) selected.add(value) else selected.remove(value)
                                },
                            )
                        } else ListItem(
                            headlineContent = {
                                Text(entries[index].toString())
                            },
                            supportingContent = {
                                Text(summaries[index].toString())
                            },
                            leadingContent = {
                                Checkbox(checked = selected.contains(value), onCheckedChange = null)
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = ComposeColor.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (selected.contains(value)) {
                                        selected.remove(value)
                                    } else {
                                        selected.add(value)
                                    }
                                    haptics.performHapticFeedback(
                                        HapticFeedbackType.SegmentTick,
                                    )
                                },
                        )
                    }
                }
                if (useMiuix) {
                    MiDialogButtons(
                        onCancel = dialog::dismiss,
                        onConfirm = {
                            listener.onSelected(selected.toTypedArray())
                            dialog.dismiss()
                        },
                        confirmText = activity.getString(R.string.settings_import_action),
                        enabled = selected.isNotEmpty(),
                    )
                } else Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(onClick = dialog::dismiss) {
                        Text(activity.getString(R.string.settings_cancel))
                    }
                    Button(
                        onClick = {
                            listener.onSelected(selected.toTypedArray())
                            dialog.dismiss()
                        },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.padding(start = 12.dp),
                    ) {
                        Text(
                            activity.getString(
                                R.string.settings_import_action,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun showResolutionList(
        title: CharSequence,
        entries: Array<CharSequence>,
        values: Array<CharSequence>,
        currentValue: String,
        customValues: Set<String>,
        fallbackValue: String,
        selectionListener: ListSelectionListener,
        addListener: TextSubmissionListener,
        removeListener: TextRemovalListener,
    ): PageModal = showDialog(title) { dialog ->
        val haptics = LocalHapticFeedback.current
        val options = remember(entries, values, customValues) {
            mutableStateListOf<ResolutionDialogEntry>().apply {
                entries.indices.forEach { index ->
                    val value = values[index].toString()
                    add(
                        ResolutionDialogEntry(
                            label = entries[index].toString(),
                            value = value,
                            custom = customValues.contains(value),
                        ),
                    )
                }
            }
        }
        var selectedValue by remember(currentValue) {
            mutableStateOf(currentValue)
        }
        val widthInput = rememberTextFieldState()
        val heightInput = rememberTextFieldState()
        val dimensionFilter = remember {
            InputTransformation {
                if (length > 5 || !asCharSequence().all(Char::isDigit)) revertAllChanges()
            }
        }
        var validationError by remember(widthInput.text, heightInput.text) {
            mutableStateOf<CharSequence?>(null)
        }
        var editing by remember { mutableStateOf(false) }
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        val widthFocus = remember { FocusRequester() }
        val submitCustomResolution = {
            addCustomResolution(
                widthInput.text.toString(),
                heightInput.text.toString(),
                options,
                addListener,
                onError = { validationError = it },
                onAdded = {
                    selectedValue = it
                    if (editing) {
                        keyboard?.hide()
                        focus.clearFocus()
                        dialog.dismiss()
                    }
                    widthInput.clearText()
                    heightInput.clearText()
                },
            )
        }

        SettingsDialogCard(title = title, scrollable = editing) {
            if (useMiuix && !editing) {
                val choices = rememberScrollState()
                Column(Modifier.weight(1f, fill = false).heightIn(max = 410.dp).scrollEndHaptic().verticalScroll(choices)) {
                    options.forEach { option ->
                        MiChoice(option.label, option.value == selectedValue,
                            onClick = {
                                if (dialog.isShowing()) {
                                    dialog.dismiss()
                                    selectionListener.onSelected(option.value)
                                }
                            },
                            remove = if (!option.custom) null else { {
                                removeListener.onRemoved(option.value)
                                options.remove(option)
                                if (selectedValue == option.value) selectedValue = fallbackValue
                            } },
                        )
                    }
                }
                GlassDialogButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth().testTag("resolution.custom")) {
                    MiGlyph(R.drawable.ic_m3_add, size = 18.dp, tint = MiuixTheme.colorScheme.primary)
                    MiText(activity.getString(R.string.settings_custom_resolution_add), Modifier.padding(start = 6.dp),
                        style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.primary)
                }
                return@SettingsDialogCard
            }
            if (useMiuix) {
                LaunchedEffect(widthFocus) {
                    widthFocus.requestFocus()
                    keyboard?.show()
                }
            } else Column(
                modifier = Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                options.forEach { option ->
                    ListItem(
                        headlineContent = { Text(option.label) },
                        leadingContent = {
                            RadioButton(selected = option.value == selectedValue, onClick = null)
                        },
                        trailingContent = if (option.custom) {
                            {
                                IconButton(
                                    onClick = {
                                        removeListener.onRemoved(option.value)
                                        options.remove(option)
                                        if (selectedValue == option.value) {
                                            selectedValue = fallbackValue
                                        }
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            R.drawable.ic_m3_delete,
                                        ),
                                        contentDescription = activity.getString(
                                            R.string.settings_custom_resolution_remove,
                                        ),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = ComposeColor.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (option.value != selectedValue) {
                                    haptics.performHapticFeedback(
                                        HapticFeedbackType.SegmentTick,
                                    )
                                }
                                selectionListener.onSelected(option.value)
                                dialog.dismiss()
                            },
                    )
                }
            }
            if (!useMiuix) HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorField(
                    state = widthInput,
                    inputTransformation = dimensionFilter,
                    modifier = Modifier.weight(1f).focusRequester(widthFocus).testTag("resolution.width"),
                    label = activity.getString(R.string.settings_custom_resolution_width),
                    isError = validationError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                )
                Text(
                    text = "×",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Normal,
                )
                EditorField(
                    state = heightInput,
                    inputTransformation = dimensionFilter,
                    modifier = Modifier.weight(1f).testTag("resolution.height"),
                    label = activity.getString(R.string.settings_custom_resolution_height),
                    isError = validationError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { submitCustomResolution() },
                )
            }
            validationError?.let { error ->
                Text(
                    text = error.toString(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (useMiuix) {
                MiDialogButtons(
                    onCancel = {
                        keyboard?.hide()
                        focus.clearFocus()
                        editing = false
                        validationError = null
                    },
                    onConfirm = submitCustomResolution,
                    enabled = widthInput.text.isNotBlank() && heightInput.text.isNotBlank(),
                )
            } else Button(
                onClick = submitCustomResolution,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_m3_add),
                    contentDescription = null,
                )
                Text(
                    text = activity.getString(
                        R.string.settings_custom_resolution_add,
                    ),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }

    fun showSlider(
        title: CharSequence,
        message: CharSequence?,
        minimum: Int,
        maximum: Int,
        step: Int,
        currentValue: Int,
        formatter: IntegerFormatter,
        normalizer: IntegerNormalizer,
        listener: IntegerSelectionListener,
    ): PageModal = showDialog(title) { dialog ->
        var value by remember(currentValue) {
            mutableIntStateOf(normalizer.normalize(currentValue))
        }
        SettingsDialogCard(title = title, scrollable = true) {
            message?.takeIf { it.isNotEmpty() }?.let {
                Text(
                    text = it.toString(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            EditorValue(formatter.format(value).toString())
            MoonlightStepSlider(
                value = value.toFloat(),
                onValueChange = { candidate ->
                    normalizer.normalize(candidate.roundToInt()).toFloat()
                },
                valueRange = minimum.toFloat()..maximum.toFloat(),
                steps = if (useMiuix) ((maximum - minimum) / step.coerceAtLeast(1) - 1).coerceAtLeast(0) else 0,
                onEffectiveValueChanged = { value = it.roundToInt() },
            )
            ConfirmButtons(
                onCancel = dialog::dismiss,
                onConfirm = {
                    listener.onSelected(value)
                    dialog.dismiss()
                },
            )
        }
    }

    fun showDiscreteListSlider(
        title: CharSequence,
        entries: Array<CharSequence>,
        values: Array<CharSequence>,
        currentValue: String,
        listener: ListSelectionListener,
    ): PageModal = showDialog(title) { dialog ->
        val initialIndex = values.indexOfFirst { it.toString() == currentValue }
            .coerceAtLeast(0)
        var selectedIndex by remember(currentValue, values.size) {
            mutableIntStateOf(initialIndex)
        }
        SettingsDialogCard(title = title, scrollable = true) {
            EditorValue(entries.getOrNull(selectedIndex)?.toString().orEmpty())
            MoonlightStepSlider(
                value = selectedIndex.toFloat(),
                onValueChange = { it.roundToInt().coerceIn(entries.indices) .toFloat() },
                valueRange = 0f..entries.lastIndex.toFloat(),
                steps = (entries.size - 2).coerceAtLeast(0),
                onEffectiveValueChanged = { selectedIndex = it.roundToInt() },
            )
            ConfirmButtons(
                onCancel = dialog::dismiss,
                onConfirm = {
                    listener.onSelected(values[selectedIndex].toString())
                    dialog.dismiss()
                },
            )
        }
    }

    fun showSegmentedList(
        title: CharSequence,
        entries: Array<CharSequence>,
        values: Array<CharSequence>,
        currentValue: String,
        listener: ListSelectionListener,
    ): PageModal = showDialog(title) { dialog ->
        var selectedIndex by remember(currentValue, values.size) {
            mutableIntStateOf(
                values.indexOfFirst { it.toString() == currentValue }
                    .coerceAtLeast(0),
            )
        }
        val haptics = LocalHapticFeedback.current
        SettingsDialogCard(title = title) {
            if (useMiuix) {
                Column(Modifier.weight(1f, fill = false).scrollEndHaptic().verticalScroll(rememberScrollState())) {
                    entries.forEachIndexed { index, entry ->
                        MiChoice(entry.toString(), selectedIndex == index, onClick = { selectedIndex = index })
                    }
                }
            } else SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = selectedIndex == index,
                        onClick = {
                            if (selectedIndex != index) {
                                selectedIndex = index
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.SegmentTick,
                                )
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = entries.size,
                        ),
                        label = { Text(entry.toString(), maxLines = 1) },
                    )
                }
            }
            ConfirmButtons(
                onCancel = dialog::dismiss,
                onConfirm = {
                    listener.onSelected(values[selectedIndex].toString())
                    dialog.dismiss()
                },
            )
        }
    }

    fun showText(
        title: CharSequence,
        message: CharSequence?,
        currentValue: String,
        decimal: Boolean,
        maxLength: Int,
        listener: TextSubmissionListener,
    ): PageModal = showDialog(title) { dialog ->
        val value = rememberTextFieldState(currentValue)
        var validationError by remember(value.text) {
            mutableStateOf<CharSequence?>(null)
        }
        val submit = {
            validationError = listener.onSubmitted(value.text.toString())
            if (validationError == null) {
                dialog.dismiss()
            }
        }
        SettingsDialogCard(title = title, scrollable = true) {
            message?.takeIf { it.isNotEmpty() }?.let {
                Text(
                    text = it.toString(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            EditorField(
                state = value,
                inputTransformation = remember(maxLength) {
                    if (maxLength > 0) InputTransformation.maxLengthReject(maxLength) else null
                },
                modifier = Modifier.fillMaxWidth(),
                isError = validationError != null,
                error = validationError?.toString(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (decimal) {
                        KeyboardType.Decimal
                    } else {
                        KeyboardType.Text
                    },
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { submit() },
            )
            ConfirmButtons(
                onCancel = dialog::dismiss,
                onConfirm = submit,
            )
        }
    }

    private fun showDialog(title: CharSequence, content: @Composable (PageModal) -> Unit): PageModal {
        val page = PageOverlays.forPage(activity)
        if (page != null) {
            return page.present { modal, backdrop ->
                val keyboard = with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() }
                val tight = keyboard > 0.dp && windowSizeDp().height - keyboard < 240.dp
                val caption = title.toString().trim()
                GlassDialog(
                    modifier = Modifier.semantics { paneTitle = caption },
                    title = if (tight) null else caption, show = modal.visible, backdrop = backdrop,
                    onDismissRequest = modal::dismiss, onDismissFinished = modal::finish,
                    insideMargin = if (tight) DpSize(16.dp, 8.dp) else DpSize(20.dp, 20.dp),
                ) {
                    content(modal)
                }
            }
        }
        val dialog = ComponentDialog(activity)
        val modal = PageModal(dialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { MoonlightThemeFromSettings { content(modal) } }
        }
        dialog.setContentView(composeView)
        dialog.showWithMoonlightStyle()
        return modal
    }

    private fun addCustomResolution(
        widthInput: String,
        heightInput: String,
        options: MutableList<ResolutionDialogEntry>,
        listener: TextSubmissionListener,
        onError: (CharSequence?) -> Unit,
        onAdded: (String) -> Unit,
    ) {
        val input = "${widthInput.trim()}x${heightInput.trim()}"
        val error = listener.onSubmitted(input)
        onError(error)
        if (error != null) {
            return
        }
        val resolution = CustomResolution.parse(input) ?: return
        val value = resolution.toStorageValue()
        options.add(
            ResolutionDialogEntry(
                label = activity.getString(
                    R.string.settings_custom_resolution_entry,
                    resolution.width,
                    resolution.height,
                ),
                value = value,
                custom = true,
            ),
        )
        onAdded(value)
    }

    private data class ResolutionDialogEntry(
        val label: String,
        val value: String,
        val custom: Boolean,
    )

    @Composable
    private fun SettingsDialogCard(
        title: CharSequence,
        scrollable: Boolean = false,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        if (useMiuix) {
            Column(
                modifier = Modifier.fillMaxWidth().testTag("settings.editor")
                    .then(if (scrollable) Modifier.scrollEndHaptic().verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        } else MoonlightDialogSurface(maxWidth = 520.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(title.toString(), style = MaterialTheme.typography.headlineSmall)
                content()
            }
        }
    }

    @Composable
    private fun EditorValue(value: String) {
        if (useMiuix) MiText(value, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.primary)
        else Text(value, style = MaterialTheme.typography.headlineMedium)
    }

    private val choiceSpacing = PaddingValues(horizontal = 4.dp, vertical = 14.dp)

    @Composable
    private fun MiChoice(label: String, selected: Boolean, onClick: () -> Unit, remove: (() -> Unit)? = null) {
        RadioButtonPreference(
            title = label.trim(), selected = selected, onClick = onClick,
            radioButtonLocation = RadioButtonLocation.End, insideMargin = choiceSpacing,
            endActions = if (remove == null) null else { {
                MiIconButton(onClick = remove) {
                    MiGlyph(R.drawable.ic_m3_delete, size = 20.dp, tint = MiuixTheme.colorScheme.error,
                        description = activity.getString(R.string.settings_custom_resolution_remove))
                }
            } },
        )
    }

    @Composable
    private fun EditorField(
        state: TextFieldState, inputTransformation: InputTransformation?, modifier: Modifier, isError: Boolean,
        keyboardOptions: KeyboardOptions, onKeyboardAction: KeyboardActionHandler? = null,
        label: String = "", error: String? = null,
    ) {
        if (useMiuix) {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassTextField(state, modifier = Modifier.fillMaxWidth(), inputTransformation = inputTransformation,
                    label = label, useLabelAsPlaceholder = true,
                    colors = GlassTextFieldDefaults.textFieldColors(
                        borderColor = if (isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
                    ),
                    lineLimits = TextFieldLineLimits.SingleLine, keyboardOptions = keyboardOptions,
                    onKeyboardAction = onKeyboardAction)
                if (error != null) MiText(error, color = MiuixTheme.colorScheme.error, style = MiuixTheme.textStyles.body2)
            }
        } else OutlinedTextField(state, modifier, inputTransformation = inputTransformation,
            label = if (label.isBlank()) null else { { Text(label) } }, lineLimits = TextFieldLineLimits.SingleLine,
            isError = isError, supportingText = error?.let { { Text(it) } },
            keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction)
    }

    @Composable
    private fun ConfirmButtons(
        onCancel: () -> Unit,
        onConfirm: () -> Unit,
    ) {
        if (useMiuix) {
            MiDialogButtons(onCancel, onConfirm)
            return
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            OutlinedButton(onClick = onCancel) {
                Text(activity.getString(R.string.settings_cancel))
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier.padding(start = 12.dp),
            ) {
                Text(activity.getString(R.string.settings_ok))
            }
        }
    }

}
