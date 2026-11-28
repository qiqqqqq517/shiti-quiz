package com.shiti.quiz.state

import com.shiti.quiz.importer.model.QuestionType

internal enum class HomeStudyEntry {
    RETURN_EXAM, CONTINUE_PRACTICE, CONTINUE_SAVED, DIRECT_START, IMPORT, ADJUST_SCOPE
}

/** Legacy progress has no timestamp or mode metadata; never describe this fallback as the latest session. */
internal data class NativePracticeContinuation(
    val types: Set<QuestionType>,
    val nextIndex: Int,
    val recite: Boolean
)

internal fun StudySessionController.homePracticeContinuation(
    preferredTypes: Set<QuestionType>
): NativePracticeContinuation? {
    val scope = currentPracticeScopeKey()
    val sources = activePracticePoolSources()
    if (sources.isEmpty()) return null
    val preferredKey = sequentialProgressKey(null, preferredTypes)
    val progress = if (practiceReciteModeEnabled) practiceReciteSequentialProgress else practiceSequentialProgress
    return progress.entries.sortedWith(compareBy<Map.Entry<String, Int>> { it.key != preferredKey }.thenBy { it.key })
        .firstNotNullOfOrNull { (key, index) ->
            val (savedScope, savedTypes) = decodeSequentialProgressKey(key) ?: return@firstNotNullOfOrNull null
            if (savedScope != scope || index < 0) return@firstNotNullOfOrNull null
            val types = savedTypes ?: sources.mapTo(mutableSetOf()) { it.question.type }
            val count = sources.count { it.question.type in types }
            if (index !in 0 until count) return@firstNotNullOfOrNull null
            NativePracticeContinuation(types, index, practiceReciteModeEnabled)
        }
}

internal fun StudySessionController.resumeHomePractice(
    continuation: NativePracticeContinuation,
    preferredMode: String
): Boolean = startSequentialPracticeSession(
    questionCount = Int.MAX_VALUE,
    allowedTypes = continuation.types,
    startMode = QuizRepository.SEQUENTIAL_START_CUSTOM,
    customStartNumber = continuation.nextIndex + 1,
    practiceMode = preferredMode,
    batchGroupSize = preferredPracticeBatchGroupSize()
)
