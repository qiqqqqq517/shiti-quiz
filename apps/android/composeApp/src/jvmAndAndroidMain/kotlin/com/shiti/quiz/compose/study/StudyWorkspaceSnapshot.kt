package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef

/** Detached projection loaded on IO; refreshes never replace an active session's question snapshots. */
internal data class StudyWorkspaceSnapshot(
    val banks: List<ContinuationBank>,
    val sources: List<StudyQuestionRef>,
    val slashed: Set<Pair<String, String>>,
    val slashedKeys: Set<String>,
    val practiced: Set<String>,
    val practiceProgress: Map<String, Int>,
    val reciteProgress: Map<String, Int>,
    val setup: StudySetup,
    val favorites: Set<Pair<String, String>>,
    val preferences: StudyUiPreferences
)

internal data class StudyUiPreferences(
    val practiceOptionShuffle: Boolean,
    val examOptionShuffle: Boolean,
    val compactOptions: Boolean,
    val allowSlash: Boolean,
    val allowQuickEdit: Boolean,
    val aiAnalysis: Boolean,
    val allowMissingReference: Boolean,
    val nextRequiresResult: Boolean
)

internal fun loadStudyWorkspace(
    readBanks: () -> List<ContinuationBank>,
    readSlashed: () -> Set<Pair<String, String>>,
    readPracticed: () -> Set<String>,
    readProgress: (Boolean) -> Map<String, Int>,
    readSetup: (String, Set<String>, Boolean) -> StudySetup,
    initialBankId: String?,
    launch: StudyLaunch?,
    readFavorites: () -> Set<Pair<String, String>> = { emptySet() },
    readSetting: (String, String) -> String = { _, default -> default }
): StudyWorkspaceSnapshot {
    val banks = readBanks()
    val sources = banks.flatMap { bank ->
        bank.questions.map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) }
    }
    val scopes = buildSet {
        add("ALL")
        sources.forEach { ref -> add("BANK:${ref.bankId}"); add("GROUP:${ref.groupName}") }
    }
    val initialScope = initialBankId?.takeIf { id -> sources.any { it.bankId == id } }?.let { "BANK:$it" }
    val setup = readSetup(initialScope ?: "ALL", scopes, initialScope != null).let {
        if (launch == null) it else it.copy(
            start = "first", types = launch.refs.map { ref -> ref.question.type }.toSet(),
            allQuestions = true, random = false, preferUnseen = false
        )
    }
    val slashed = readSlashed()
    return StudyWorkspaceSnapshot(
        banks, sources, slashed, slashed.mapTo(mutableSetOf()) { (bank, question) -> "$bank#$question" },
        readPracticed(), readProgress(false), readProgress(true), setup, readFavorites(),
        StudyUiPreferences(
            practiceOptionShuffle = readSetting("practice_option_shuffle_enabled", "false") == "true",
            examOptionShuffle = readSetting("exam_option_shuffle_enabled", "false") == "true",
            compactOptions = readSetting("compact_options_enabled", "false") == "true",
            allowSlash = readSetting("practice_slash_enabled", "false") == "true",
            allowQuickEdit = readSetting("practice_quick_edit_enabled", "false") == "true",
            aiAnalysis = readSetting("ai_single_question_analysis_enabled", "true") == "true",
            allowMissingReference = readSetting("ai_missing_answer_reference_enabled", "false") == "true",
            nextRequiresResult = readSetting("practice_next_requires_result", "false") == "true"
        )
    )
}
