package com.shiti.quiz.data

import android.content.Context
import android.content.SharedPreferences

/** Keeps small preferences independent from question and study-content serialization. */
internal class AndroidSettingsStore(context: Context) {
    private val appContext = context.applicationContext

    fun save(values: Map<String, Any>) {
        AndroidQuizStorage.open(appContext).saveSettings(encode(values))
    }

    companion object {
        private val booleanKeys = setOf(
            "practice_next_requires_result",
            "remember_practice_settings",
            "swipe_navigation_enabled",
            "practice_auto_submit_enabled",
            "practice_auto_next_enabled",
            "practice_batch_auto_next_enabled",
            "practice_inline_answer_settings_enabled",
            "practice_recite_mode_enabled",
            "practice_slash_enabled",
            "practice_quick_edit_enabled",
            "practice_option_shuffle_enabled",
            "practice_prefer_unseen_enabled",
            "screen_reader_assist_enabled",
            "exam_auto_next_enabled",
            "exam_option_shuffle_enabled",
            "wrong_book_smart_review_enabled",
            "wrong_book_advanced_review_settings_enabled",
            "remember_wrong_book_state",
            "remember_exam_settings",
            "startup_splash_enabled",
            "dark_theme_enabled",
            "card_animation_enabled",
            "shiti_mode_enabled",
            "tablet_side_navigation_enabled",
            "phone_ink_annotations_enabled",
            "compact_options_enabled",
            "ai_refactor_enabled",
            "ai_review_enabled",
            "ai_analysis_enabled",
            "ai_answer_enabled",
            "ai_single_question_analysis_enabled",
            "ai_missing_answer_reference_enabled",
            "ai_only_anomaly",
            "ai_require_confirm",
        )

        private val intKeys = setOf(
            "wrong_book_remembered_custom_count",
            "practice_preferred_custom_count",
            "practice_preferred_batch_custom_size",
            "exam_preferred_custom_count",
            "exam_preferred_duration_minutes",
            "ai_max_questions",
            "ai_timeout_seconds",
            "ai_refactor_max_chars",
        )

        private val stringKeys = setOf(
            "wrong_book_scope_mode",
            "wrong_book_remembered_scope_key",
            "wrong_book_remembered_filter",
            "wrong_book_remembered_sort",
            "wrong_book_remembered_type_names",
            "wrong_book_remembered_review_count_mode",
            "practice_preferred_count_mode",
            "practice_preferred_order_mode",
            "practice_preferred_type_names",
            "practice_preferred_mode",
            "practice_preferred_batch_size_mode",
            "exam_preferred_count_mode",
            "exam_preferred_group_mode",
            "exam_preferred_type_counts",
            "exam_preferred_type_scores",
            "question_font_size_mode",
            "option_font_size_mode",
            "ai_provider",
            "ai_api_base_url",
            "ai_model_name",
        )

        val keys: Set<String> = booleanKeys + intKeys + stringKeys

        // Connection profiles belong to the current device. In particular, importing a
        // backup must never redirect an existing API credential to a different endpoint.
        private val backupExcludedKeys = setOf("ai_provider", "ai_api_base_url", "ai_model_name")
        val backupKeys: Set<String> = keys - backupExcludedKeys

        fun safeBackupValues(values: Map<String, String>): Map<String, String> = values
            .filter { (key, value) ->
                key in backupKeys && when (key) {
                    in booleanKeys -> value.toBooleanStrictOrNull() != null
                    in intKeys -> value.toIntOrNull() != null
                    else -> value.length <= 80000
                }
            }

        /** Reads only explicitly supported settings; content JSON and credentials stay untouched. */
        fun snapshot(preferences: SharedPreferences): Map<String, String> = buildMap {
            booleanKeys.filter(preferences::contains).forEach { key ->
                put(key, preferences.getBoolean(key, false).toString())
            }
            intKeys.filter(preferences::contains).forEach { key ->
                put(key, preferences.getInt(key, 0).toString())
            }
            stringKeys.filter(preferences::contains).forEach { key ->
                preferences.getString(key, null)?.let { put(key, it) }
            }
        }

        fun encode(values: Map<String, Any>): Map<String, String> {
            require(values.all { (key, value) ->
                (key in booleanKeys && value is Boolean) ||
                    (key in intKeys && value is Int) ||
                    (key in stringKeys && value is String)
            }) { "设置包含未知字段或不兼容的值类型。" }
            return values.mapValues { it.value.toString() }
        }
    }
}
