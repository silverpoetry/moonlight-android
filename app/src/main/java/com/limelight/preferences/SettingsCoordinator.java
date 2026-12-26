package com.limelight.preferences;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Display;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.view.WindowCompat;

import com.limelight.AboutActivity;
import com.limelight.BaseActivity;
import com.limelight.R;
import com.limelight.binding.video.gl.GlDeviceSnapshotStore;
import com.limelight.binding.video.gl.android.SharedPreferencesGlDeviceSnapshotStore;
import com.limelight.settings.android.AndroidAppPresentationSettingsLoader;
import com.limelight.platform.AndroidDisplayCompat;
import com.limelight.integration.xiaomi.XiaomiRefreshRateOverrideController;
import com.limelight.settings.app.AppPresentationSettingKeys;
import com.limelight.settings.app.AppPresentationSettings;
import com.limelight.settings.input.InputSettingKeys;
import com.limelight.settings.platform.PlatformIntegrationSettingKeys;
import com.limelight.settings.stream.StreamResolutionSettingKeys;
import com.limelight.settings.stream.StreamVideoSettingKeys;
import com.limelight.utils.BackNavigationRegistration;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.UiHelper;
import com.limelight.virtualcontrols.layout.android.AndroidVirtualControlLayoutRepository;

import java.util.ArrayList;

/** One settings model and mutation path for the home pager and standalone details. */
public final class SettingsCoordinator {
    private static final String EXTRA_SECTION_ID =
            "com.limelight.preferences.StreamSettings.SECTION_ID";
    private static final String STATE_SECTION_KEY =
            "settings.selected_section_key";
    private static final String STATE_ROOT_SCROLL_INDEX =
            "settings.root_scroll_index";
    private static final String STATE_ROOT_SCROLL_OFFSET =
            "settings.root_scroll_offset";
    private static final String STATE_SECTION_SCROLL_INDEX =
            "settings.section_scroll_index";
    private static final String STATE_SECTION_SCROLL_OFFSET =
            "settings.section_scroll_offset";
    private static final String STATE_SECTION_RAIL_SCROLL_INDEX =
            "settings.section_rail_scroll_index";
    private static final String STATE_SECTION_RAIL_SCROLL_OFFSET =
            "settings.section_rail_scroll_offset";
    private static final String STATE_DOCUMENT_REQUEST_CODE =
            "settings.document_request_code";

    private AppPresentationSettings previousPresentationSettings;
    private int previousDisplayPixelCount;
    private SettingsStore store;
    private GlDeviceSnapshotStore glDeviceSnapshotStore;
    private ArrayList<SettingsSection> sections = new ArrayList<>();
    private SettingsScreenModel screenModel =
            new SettingsScreenModel(sections);
    private int selectedSectionIndex = -1;
    private final SettingsNavigationState navigationState =
            new SettingsNavigationState();
    private String nativeFrameRateValue;
    private BackNavigationRegistration backNavigationRegistration;
    private SettingsDocumentController documentController;
    private SettingsMutationController mutationController;
    private SettingsChangeEffectScheduler changeEffectScheduler;
    private SettingsDialogPresenter dialogPresenter;
    private SettingsScreenRenderer screenRenderer;
    private boolean sectionActivity;
    private boolean sectionLaunchPending;
    private boolean reloadAfterPause;
    private boolean xiaomiRefreshRateChangePending;
    private final BaseActivity activity;
    private final boolean embedded;
    private final ActivityResultLauncher<Intent> documentLauncher;
    private Bundle pendingState;

    public SettingsCoordinator(BaseActivity activity, Bundle savedInstanceState, boolean embedded) {
        this.activity = activity;
        this.embedded = embedded;
        this.pendingState = savedInstanceState;
        documentLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> handleDocumentActivityResult(result.getResultCode(), result.getData()));
    }

    /** Only materialize the settings model after the home frame is visible. */
    public SettingsScreenRenderer renderer() {
        if (screenRenderer == null) {
            initialize(pendingState);
            pendingState = null;
        }
        return screenRenderer;
    }

    void handleDocumentActivityResult(int resultCode, Intent data) {
        // A restored result may arrive before the first pager frame after process death.
        if (embedded && screenRenderer == null && pendingState != null) {
            renderer();
        }
        if (documentController != null) {
            documentController.handleActivityResult(resultCode, data);
        }
    }

    void reloadSettings() {
        captureNavigationScroll();

        Display.Mode mode = AndroidDisplayCompat
                .getActivityDisplay(activity)
                .getMode();
        previousDisplayPixelCount =
                mode.getPhysicalWidth() * mode.getPhysicalHeight();

        sections = SettingsRegistry.load(activity);
        screenModel = new SettingsScreenModel(sections);
        screenModel.linkDependencyDefaults();
        nativeFrameRateValue = null;
        initializeRuntimeSettings();
        screenModel.removeEmptySections();
        if (sectionActivity &&
                !navigationState.hasSelectedSection()) {
            activity.finish();
            return;
        }
        selectedSectionIndex =
                screenModel.findSectionIndex(
                        navigationState.getSelectedSectionId());
        if (navigationState.hasSelectedSection() &&
                selectedSectionIndex < 0) {
            if (sectionActivity) {
                activity.finish();
                return;
            }
            navigationState.selectFeatured();
        }
        if (screenRenderer != null) {
            renderSettings();
        }
    }

    private void initialize(Bundle savedInstanceState) {
        previousPresentationSettings = AndroidAppPresentationSettingsLoader.load(activity);
        store = new SettingsStore(activity);
        glDeviceSnapshotStore =
                new SharedPreferencesGlDeviceSnapshotStore(activity);
        AndroidVirtualControlLayoutRepository layoutRepository =
                new AndroidVirtualControlLayoutRepository(activity);
        mutationController = new SettingsMutationController(store);
        changeEffectScheduler = new SettingsChangeEffectScheduler(
                () -> {
                    if (!activity.isFinishing()) {
                        reloadSettings();
                    }
                },
                () -> {
                    if (!activity.isFinishing()) {
                        refreshAfterItemChanged();
                    }
                },
                () -> {
                    if (!activity.isFinishing()) {
                        activity.recreate();
                    }
                });
        dialogPresenter = createDialogPresenter();
        int pendingDocumentRequest = savedInstanceState == null
                ? SettingsDocumentController.NO_PENDING_REQUEST
                : savedInstanceState.getInt(
                        STATE_DOCUMENT_REQUEST_CODE,
                        SettingsDocumentController.NO_PENDING_REQUEST);
        documentController = new SettingsDocumentController(
                activity,
                store.repository,
                layoutRepository,
                dialogPresenter,
                documentLauncher::launch,
                pendingDocumentRequest,
                this::handleConfigurationImported);
        sectionActivity = !embedded && activity.getIntent().hasExtra(EXTRA_SECTION_ID);
        String requestedSectionId = sectionActivity
                ? activity.getIntent().getStringExtra(EXTRA_SECTION_ID)
                : null;
        if (savedInstanceState != null) {
            String sectionId = savedInstanceState.getString(
                    STATE_SECTION_KEY);
            if (sectionId != null) {
                navigationState.selectSection(sectionId);
            }
            navigationState.setContentScroll(
                    null,
                    readScrollPosition(
                            savedInstanceState,
                            STATE_ROOT_SCROLL_INDEX,
                            STATE_ROOT_SCROLL_OFFSET));
            if (sectionId != null) {
                navigationState.setContentScroll(
                        sectionId,
                        readScrollPosition(
                                savedInstanceState,
                                STATE_SECTION_SCROLL_INDEX,
                                STATE_SECTION_SCROLL_OFFSET));
            }
            navigationState.setSectionRailScroll(
                    readScrollPosition(
                            savedInstanceState,
                            STATE_SECTION_RAIL_SCROLL_INDEX,
                            STATE_SECTION_RAIL_SCROLL_OFFSET));
        }
        if (sectionActivity &&
                !navigationState.hasSelectedSection() &&
                requestedSectionId != null &&
                !requestedSectionId.isEmpty()) {
            navigationState.selectSection(requestedSectionId);
        }
        screenRenderer = createScreenRenderer();

        if (!embedded) {
            activity.setContentView(screenRenderer.createRootView());
            configureImmersiveSettingsWindow();
            UiHelper.setStatusBarLightMode(activity.getWindow(),
                    !AndroidAppPresentationSettingsLoader.shouldUseDarkTheme(activity, previousPresentationSettings));
            registerBackCallback();
        }
        reloadSettings();
    }

    private SettingsDialogPresenter createDialogPresenter() {
        return new SettingsDialogPresenter(
                activity,
                store,
                new SettingsDialogPresenter.Listener() {
                    @Override
                    public void onListValueSelected(
                            SettingsItem item,
                            String value) {
                        handleListValueSelected(item, value);
                    }

                    @Override
                    public void onSliderValueSelected(
                            SettingsItem item,
                            int value) {
                        applyChangeResult(
                                mutationController.changeInteger(
                                        item,
                                        value));
                    }

                    @Override
                    public CharSequence onTextValueSubmitted(
                            SettingsItem item,
                            String value) {
                        return handleTextValueSubmitted(item, value);
                    }

                    @Override
                    public CharSequence onCustomResolutionSubmitted(
                            SettingsItem item,
                            String value) {
                        SettingsMutationController.ChangeResult result =
                                mutationController.addCustomResolution(
                                        item,
                                        value);
                        if (!result.isAccepted()) {
                            return customResolutionError(
                                    result.getValidationError());
                        }
                        applyChangeResult(result);
                        return null;
                    }

                    @Override
                    public void onCustomResolutionRemoved(String value) {
                        applyChangeResult(
                                mutationController
                                        .removeCustomResolution(value));
                    }
                });
    }

    private SettingsScreenRenderer createScreenRenderer() {
        return new SettingsScreenRenderer(
                activity,
                new SettingsScreenRenderer.Listener() {
                    @Override
                    public void onBackRequested() {
                        handleBackNavigation();
                    }

                    @Override
                    public void onSectionRequested(int sectionIndex) {
                        openSection(sectionIndex);
                    }

                    @Override
                    public void onItemRequested(String itemId) {
                        handleItemClick(requireItem(itemId));
                    }

                    @Override
                    public void onSwitchChanged(
                            String itemId,
                            boolean checked) {
                        handleSwitchChanged(
                                requireItem(itemId),
                                checked);
                    }

                    @Override
                    public void onInlineChoiceChanged(
                            String itemId,
                            String value) {
                        handleListValueSelected(
                                requireItem(itemId),
                                value);
                    }

                    @Override
                    public void onInlineSliderChanged(
                            String itemId,
                            int value) {
                        applyChangeResult(
                                mutationController.changeInteger(
                                        requireItem(itemId),
                                        value));
                    }
                });
    }

    public void onResume() {
        if (screenRenderer == null) return;
        AppPresentationSettings currentPresentationSettings =
                AndroidAppPresentationSettingsLoader.load(activity);
        if (!previousPresentationSettings.getThemeMode().equals(
                        currentPresentationSettings.getThemeMode()) ||
                !previousPresentationSettings.getLanguage().equals(
                        currentPresentationSettings.getLanguage())) {
            activity.recreate();
            return;
        }
        sectionLaunchPending = false;
        if (reloadAfterPause &&
                screenRenderer != null &&
                screenRenderer.hasContent()) {
            reloadSettings();
        }
        reloadAfterPause = false;
    }

    public void onPause() {
        reloadAfterPause = true;
    }

    public void onConfigurationChanged() {
        if (screenRenderer == null) return;
        if (previousPresentationSettings.followsSystemTheme()) {
            UiHelper.setStatusBarLightMode(
                    activity.getWindow(),
                    !AndroidAppPresentationSettingsLoader.shouldUseDarkTheme(
                            activity,
                            previousPresentationSettings));
        }
        Display.Mode mode = AndroidDisplayCompat
                .getActivityDisplay(activity)
                .getMode();
        int displayPixelCount =
                mode.getPhysicalWidth() * mode.getPhysicalHeight();
        if (displayPixelCount != previousDisplayPixelCount) {
            reloadSettings();
            return;
        }
        if (screenRenderer != null) {
            captureNavigationScroll();
            renderSettings();
        }
    }

    public void save(Bundle outState) {
        if (screenRenderer == null) {
            if (pendingState != null) outState.putAll(pendingState);
            return;
        }
        captureNavigationScroll();
        String sectionId = navigationState.getSelectedSectionId();
        outState.putString(STATE_SECTION_KEY, sectionId);
        writeScrollPosition(
                outState,
                STATE_ROOT_SCROLL_INDEX,
                STATE_ROOT_SCROLL_OFFSET,
                navigationState.getContentScroll(null));
        if (sectionId != null) {
            writeScrollPosition(
                    outState,
                    STATE_SECTION_SCROLL_INDEX,
                    STATE_SECTION_SCROLL_OFFSET,
                    navigationState.getContentScroll(sectionId));
        }
        writeScrollPosition(
                outState,
                STATE_SECTION_RAIL_SCROLL_INDEX,
                STATE_SECTION_RAIL_SCROLL_OFFSET,
                navigationState.getSectionRailScrollPosition());
        if (documentController != null) {
            outState.putInt(
                    STATE_DOCUMENT_REQUEST_CODE,
                    documentController.getPendingRequestCode());
        }
    }

    private static SettingsScrollPosition readScrollPosition(
            Bundle state,
            String indexKey,
            String offsetKey) {
        return SettingsScrollPosition.of(
                state.getInt(indexKey, 0),
                state.getInt(offsetKey, 0));
    }

    private static void writeScrollPosition(
            Bundle state,
            String indexKey,
            String offsetKey,
            SettingsScrollPosition position) {
        state.putInt(indexKey, position.getItemIndex());
        state.putInt(offsetKey, position.getItemOffset());
    }

    public void destroy() {
        if (screenRenderer != null) {
            screenRenderer.destroy();
            screenRenderer = null;
        }
        if (dialogPresenter != null) {
            dialogPresenter.destroy();
            dialogPresenter = null;
        }
        if (changeEffectScheduler != null) {
            changeEffectScheduler.destroy();
            changeEffectScheduler = null;
        }
        if (documentController != null) {
            documentController.destroy();
            documentController = null;
        }
        if (backNavigationRegistration != null) {
            backNavigationRegistration.unregister();
            backNavigationRegistration = null;
        }
        documentLauncher.unregister();
    }

    private void registerBackCallback() {
        backNavigationRegistration =
                BackNavigationRegistration.register(
                        activity,
                        this::handleBackNavigation);
    }

    private void handleBackNavigation() {
        activity.finish();
    }

    private void openSection(int sectionIndex) {
        captureNavigationScroll();
        if (screenRenderer == null) {
            return;
        }

        if (!screenRenderer.isWideLayout() || sectionActivity) {
            openCompactSection(sectionIndex);
            return;
        }

        if (sectionIndex ==
                SettingsScreenRenderer.FEATURED_SECTION_INDEX) {
            navigationState.selectFeatured();
            selectedSectionIndex =
                    SettingsScreenRenderer.FEATURED_SECTION_INDEX;
            renderWideSelection();
            return;
        }
        String sectionKey = screenModel.getSectionKey(sectionIndex);
        if (sectionKey == null) {
            return;
        }
        navigationState.selectSection(sectionKey);
        selectedSectionIndex = sectionIndex;
        renderWideSelection();
    }

    private void openCompactSection(int sectionIndex) {
        if (sectionLaunchPending ||
                sectionIndex ==
                        SettingsScreenRenderer.FEATURED_SECTION_INDEX) {
            return;
        }
        String sectionId = screenModel.getSectionKey(sectionIndex);
        if (sectionId == null) {
            return;
        }

        sectionLaunchPending = true;
        Intent intent = new Intent(activity, StreamSettings.class);
        intent.putExtra(EXTRA_SECTION_ID, sectionId);
        try {
            activity.startActivity(intent);
        }
        catch (RuntimeException exception) {
            sectionLaunchPending = false;
            throw exception;
        }
    }

    private void renderWideSelection() {
        screenRenderer.prepareContentScroll(
                navigationState.getContentScrollPosition());
        screenRenderer.setContent(
                createScreenState(),
                selectedSectionIndex,
                getCurrentProfileSummary());
        if (!screenRenderer.renderWideSelection()) {
            renderSettings();
            return;
        }
        // The wide shell and its section rail are retained in place. Reposting
        // the same rail position after every detail replacement can race the
        // touch-driven scroll state and produce a visible jump near the end of
        // the list.
    }

    private void captureNavigationScroll() {
        if (screenRenderer == null || !screenRenderer.hasContent()) {
            return;
        }
        navigationState.captureContentScroll(
                screenRenderer.captureScrollPosition());
        navigationState.captureSectionRailScroll(
                screenRenderer.captureSectionListScrollPosition());
    }

    private void renderSettings() {
        normalizeCompactRootNavigation();
        screenRenderer.prepareContentScroll(
                navigationState.getContentScrollPosition());
        screenRenderer.prepareSectionListScroll(
                navigationState.getSectionRailScrollPosition());
        screenRenderer.setContent(
                createScreenState(),
                selectedSectionIndex,
                getCurrentProfileSummary());
    }

    private void normalizeCompactRootNavigation() {
        if (sectionActivity ||
                screenRenderer == null ||
                screenRenderer.willUseWideLayout() ||
                !navigationState.hasSelectedSection()) {
            return;
        }
        navigationState.returnToRoot();
        selectedSectionIndex =
                SettingsScreenRenderer.FEATURED_SECTION_INDEX;
    }

    private void configureImmersiveSettingsWindow() {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        activity.getWindow().setNavigationBarContrastEnforced(false);
    }

    private void handleItemClick(SettingsItem item) {
        switch (item.type) {
            case SWITCH:
                boolean checked = !store.getBoolean(item);
                handleSwitchChanged(item, checked);
                break;
            case LIST:
            case INTEGER_LIST:
                if (AppPresentationSettingKeys.LANGUAGE
                        .getName()
                        .equals(item.key)) {
                    launchNativeLanguageSettings();
                }
                else {
                    dialogPresenter.showList(item);
                }
                break;
            case SLIDER:
                dialogPresenter.showSlider(item);
                break;
            case TEXT:
                dialogPresenter.showText(item);
                break;
            case ACTION:
                performAction(item.key);
                break;
            case WEB:
                if ("about".equals(item.url)) {
                    activity.startActivity(new Intent(activity, AboutActivity.class));
                }
                else {
                    HelpLauncher.launchUrl(activity, item.url);
                }
                break;
        }
    }

    private void handleSwitchChanged(
            SettingsItem item,
            boolean checked) {
        if (!PlatformIntegrationSettingKeys
                .XIAOMI_REFRESH_RATE_LIMIT_SUPPRESSION
                .getName()
                .equals(item.key)) {
            applyChangeResult(
                    mutationController.changeBoolean(
                            item,
                            checked,
                            true));
            return;
        }
        if (xiaomiRefreshRateChangePending) {
            renderSettings();
            return;
        }

        xiaomiRefreshRateChangePending = true;
        XiaomiRefreshRateOverrideController.apply(
                activity,
                checked,
                result -> activity.runOnUiThread(() -> {
                    xiaomiRefreshRateChangePending = false;
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (result == XiaomiRefreshRateOverrideController
                            .Result.APPLIED) {
                        applyChangeResult(
                                mutationController.changeBoolean(
                                        item,
                                        checked,
                                        true));
                        return;
                    }
                    renderSettings();
                    Dialog.displayDialog(
                            activity,
                            activity.getString(
                                    R.string
                                            .settings_title_root_permission_required),
                            activity.getString(
                                    R.string
                                            .settings_message_xiaomi_refresh_rate_override_failed),
                            false);
                }));
    }

    private void handleListValueSelected(
            SettingsItem item,
            String value) {
        SettingsMutationController.ChangeResult result;
        if (item.type == SettingsItem.Type.INTEGER_LIST) {
            result = mutationController.changeInteger(
                    item,
                    Integer.parseInt(value));
        }
        else {
            result = mutationController.changeList(
                    item,
                    value,
                    nativeFrameRateValue);
        }
        if (result.shouldShowNativeFrameRateWarning()) {
            Dialog.displayDialog(
                    activity,
                    activity.getString(R.string.title_native_fps_dialog),
                    activity.getString(R.string.text_native_res_dialog),
                    false);
        }
        applyChangeResult(result);
    }

    private CharSequence handleTextValueSubmitted(
            SettingsItem item,
            String value) {
        SettingsMutationController.ChangeResult result =
                mutationController.changeText(item, value);
        if (!result.isAccepted()) {
            return activity.getText(R.string.settings_invalid_bitrate);
        }
        applyChangeResult(result);
        return null;
    }

    private void handleConfigurationImported() {
        if (activity.isFinishing()) {
            return;
        }
        AppPresentationSettings current =
                AndroidAppPresentationSettingsLoader.load(activity);
        if (!previousPresentationSettings.getThemeMode().equals(
                        current.getThemeMode()) ||
                !previousPresentationSettings.getLanguage().equals(
                        current.getLanguage())) {
            activity.recreate();
            return;
        }
        reloadSettings();
    }

    private CharSequence customResolutionError(
            SettingsMutationController.ValidationError error) {
        switch (error) {
            case INVALID_CUSTOM_RESOLUTION:
                return activity.getText(
                        R.string.settings_custom_resolution_invalid);
            case DUPLICATE_CUSTOM_RESOLUTION:
                return activity.getText(
                        R.string.settings_custom_resolution_duplicate);
            case CUSTOM_RESOLUTION_LIMIT:
                return activity.getText(
                        R.string.settings_custom_resolution_limit);
            default:
                throw new IllegalArgumentException(
                        "Unexpected custom resolution error: " + error);
        }
    }

    private void applyChangeResult(
            SettingsMutationController.ChangeResult result) {
        if (!result.isAccepted()) {
            throw new IllegalArgumentException(
                    "Cannot apply a rejected settings change");
        }
        if (changeEffectScheduler != null) {
            changeEffectScheduler.schedule(
                    result.getEffect());
        }
    }

    private void refreshAfterItemChanged() {
        if (screenRenderer != null) {
            screenRenderer.updateState(
                    createScreenState(),
                    getCurrentProfileSummary());
        }
    }

    private void performAction(String key) {
        if (documentController != null) {
            documentController.perform(key);
        }
    }

    private void launchNativeLanguageSettings() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS);
            intent.addCategory(Intent.CATEGORY_DEFAULT);
            intent.setData(Uri.parse(
                    "package:" + activity.getPackageName()));
            activity.startActivity(intent, null);
        }
        catch (ActivityNotFoundException error) {
            SettingsItem item = findItem(
                    AppPresentationSettingKeys.LANGUAGE.getName());
            if (item != null) {
                dialogPresenter.showList(item);
            }
        }
    }

    private void initializeRuntimeSettings() {
        new SettingsRuntimeScreenController(
                screenModel,
                new AndroidSettingsRuntimeText(activity))
                .apply(AndroidSettingsRuntimeValues.collect(
                        activity,
                        store.repository));
        applyDeviceVisibility();
        initializeDisplayCapabilities();
    }

    private void applyDeviceVisibility() {
        SettingsVisibilityPolicy.Result visibility =
                SettingsVisibilityPolicy.evaluate(
                        AndroidSettingsDeviceCapabilities.collect(activity),
                        store.get(
                                InputSettingKeys.BAROMETER_FORCE_PRESS));
        screenModel.applyVisibility(visibility);
    }

    private void initializeDisplayCapabilities() {
        SettingsDisplayController.Result result =
                new SettingsDisplayController(
                        store,
                        screenModel,
                        new AndroidSettingsDisplayText(activity))
                        .apply(AndroidSettingsDisplayCapabilities.collect(
                                activity,
                                null,
                                glDeviceSnapshotStore.read()));
        nativeFrameRateValue = result.getNativeFrameRateValue();
    }

    private SettingsItem findItem(String key) {
        return screenModel.findItem(key);
    }

    private SettingsItem requireItem(String key) {
        SettingsItem item = findItem(key);
        if (item == null) {
            throw new IllegalStateException(
                    "Rendered settings item is missing: " + key);
        }
        return item;
    }

    private SettingsScreenState createScreenState() {
        return SettingsScreenStateFactory.create(
                sections,
                store,
                activity.getText(R.string.settings_action_open));
    }

    private String getCurrentProfileSummary() {
        SettingsItem resolution = findItem(
                StreamResolutionSettingKeys.RESOLUTION.getName());
        SettingsItem fps = findItem(
                StreamResolutionSettingKeys.FPS.getName());
        SettingsItem bitrate = findItem(
                StreamVideoSettingKeys.BITRATE_KBPS.getName());

        String resolutionText = resolution == null
                ? ""
                : resolution.getSelectedEntry(store).toString();
        String fpsText = fps == null
                ? ""
                : fps.getSelectedEntry(store).toString();
        String bitrateText = bitrate == null
                ? ""
                : bitrate.formatSliderValue(
                        bitrate.round(store.getInt(bitrate)));
        return activity.getString(
                R.string.settings_current_profile,
                resolutionText,
                fpsText,
                bitrateText);
    }

}
