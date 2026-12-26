package com.limelight.settings.android;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.os.LocaleList;

import com.limelight.settings.SettingsRepository;
import com.limelight.settings.app.AppPresentationSettingKeys;

import java.util.Objects;

/**
 * Migrates the saved language setting to Android's per-app locale API.
 */
public final class AndroidAppLocale {
    private AndroidAppLocale() {
    }

    public static void migrateToPlatformLocales(Activity activity) {
        Objects.requireNonNull(activity, "activity");
        String language =
                AndroidAppLanguageSettingsLoader.load(activity);
        if (AppPresentationSettingKeys.SYSTEM_LANGUAGE.equals(language)) {
            return;
        }
        LocaleManager localeManager =
                activity.getSystemService(LocaleManager.class);
        if (localeManager == null) {
            return;
        }
        localeManager.setApplicationLocales(
                LocaleList.forLanguageTags(language));
        SettingsRepository repository =
                AndroidSettingsRepository.create(activity);
        repository.edit()
                .put(
                        AppPresentationSettingKeys.LANGUAGE,
                        AppPresentationSettingKeys.SYSTEM_LANGUAGE)
                .apply();
    }

    /** Returns the effective user-selected language in portable schema form. */
    public static String configuredLanguage(Context context) {
        Objects.requireNonNull(context, "context");
        LocaleManager localeManager =
                context.getSystemService(LocaleManager.class);
        if (localeManager == null ||
                localeManager.getApplicationLocales().isEmpty()) {
            return AppPresentationSettingKeys.SYSTEM_LANGUAGE;
        }
        return AppPresentationSettingKeys.LANGUAGE.normalizeValue(
                localeManager.getApplicationLocales().toLanguageTags());
    }

    /** Applies a language restored from a portable configuration archive. */
    public static void applyImportedLanguage(
            Context context,
            String language) {
        Objects.requireNonNull(context, "context");
        String normalized = AppPresentationSettingKeys.LANGUAGE
                .normalizeValue(language);
        LocaleManager localeManager =
                context.getSystemService(LocaleManager.class);
        if (localeManager == null) {
            return;
        }
        localeManager.setApplicationLocales(
                AppPresentationSettingKeys.SYSTEM_LANGUAGE.equals(normalized)
                        ? LocaleList.getEmptyLocaleList()
                        : LocaleList.forLanguageTags(normalized));
        // Android 13+ owns the effective language. Keep the legacy repository
        // at its neutral value so a later migration cannot overwrite the
        // platform selection.
        AndroidSettingsRepository.create(context)
                .edit()
                .put(
                        AppPresentationSettingKeys.LANGUAGE,
                        AppPresentationSettingKeys.SYSTEM_LANGUAGE)
                .apply();
    }
}
