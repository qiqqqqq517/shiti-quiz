package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.core.study.RandomPracticeQueue
import com.shiti.quiz.data.StudyQuestionRef

/** Owns the one mutable draw queue for an active unlimited session. */
internal class RandomPracticeOwner(
    pool: List<StudyQuestionRef>,
    firstRoundPriority: Set<StudyQuestionRef> = emptySet(),
    seed: Long = System.currentTimeMillis()
) {
    private val uniquePool = pool.distinctBy(::studyQuestionKey)
    private val queue = RandomPracticeQueue(
        pool = uniquePool,
        seed = seed,
        firstRoundPriority = firstRoundPriority.mapTo(mutableSetOf(), ::studyQuestionKey)
            .let { priorityKeys -> uniquePool.filterTo(mutableSetOf()) { studyQuestionKey(it) in priorityKeys } }
    )
    private val latestSessions = mutableMapOf<String, StudySession>()

    fun initialRefs(
        mode: StudyMode,
        batchSize: Int,
        resolveCurrent: (StudyQuestionRef) -> StudyQuestionRef? = { it }
    ): List<StudyQuestionRef> =
        draw(if (mode == StudyMode.BATCH) PracticeBatchLimits.normalize(batchSize) else 1, resolveCurrent)

    fun remember(session: StudySession) {
        if (session.unlimitedRandom) latestSessions[session.id] = mergeWithLatest(session)
    }

    fun extendThrough(
        session: StudySession,
        targetIndex: Int,
        resolveCurrent: (StudyQuestionRef) -> StudyQuestionRef?
    ): StudySession {
        if (!session.unlimitedRandom) return session
        var next = mergeWithLatest(session)
        if (next.locked || targetIndex <= next.refs.lastIndex) {
            latestSessions[next.id] = next
            return next
        }
        val boundedTarget = targetIndex.toLong().coerceAtMost(next.refs.lastIndex.toLong() + PracticeBatchLimits.MAX_SIZE).toInt()
        while (next.refs.lastIndex < boundedTarget) {
            val ref = draw(1, resolveCurrent).firstOrNull() ?: break
            next = next.appendRandomRefs(listOf(ref))
        }
        latestSessions[next.id] = next
        return next
    }

    fun nextBatch(
        session: StudySession,
        resolveCurrent: (StudyQuestionRef) -> StudyQuestionRef?
    ): StudySession {
        if (!session.unlimitedRandom) return session
        var ready = mergeWithLatest(session)
        if (ready.mode != StudyMode.BATCH || !ready.batchSubmitted || ready.locked) return ready
        if (ready.currentBatchIndexes.last() == ready.refs.lastIndex) {
            val additional = draw(ready.batchSize, resolveCurrent)
            if (additional.isEmpty()) return ready
            ready = ready.appendRandomRefs(additional)
        }
        ready = ready.nextBatch()
        latestSessions[ready.id] = ready
        return ready
    }

    private fun mergeWithLatest(session: StudySession): StudySession {
        val bounded = session.copy(batchSize = PracticeBatchLimits.normalize(session.batchSize))
        val latest = latestSessions[session.id] ?: return bounded
        if (bounded.refs.size >= latest.refs.size) return bounded
        return bounded.copy(
            refs = latest.refs,
            questionScores = latest.questionScores,
            answers = latest.answers + bounded.answers,
            results = latest.results + bounded.results
        )
    }

    private fun draw(count: Int, resolveCurrent: (StudyQuestionRef) -> StudyQuestionRef?): List<StudyQuestionRef> = buildList {
        repeat(count.coerceIn(0, PracticeBatchLimits.MAX_SIZE)) {
            val seenKeys = mutableSetOf<String>()
            var repeatedCandidates = 0
            var selected: StudyQuestionRef? = null
            while (selected == null && seenKeys.size < uniquePool.size) {
                val candidate = queue.next() ?: break
                val key = studyQuestionKey(candidate)
                if (!seenKeys.add(key)) {
                    // A malformed/changed queue must not spin forever; a full duplicate pass
                    // means every reachable candidate in this scan was already checked.
                    repeatedCandidates++
                    if (repeatedCandidates >= uniquePool.size.coerceAtLeast(1)) break
                    continue
                }
                repeatedCandidates = 0
                selected = resolveCurrent(candidate)
            }
            selected?.let(::add)
        }
    }
}
