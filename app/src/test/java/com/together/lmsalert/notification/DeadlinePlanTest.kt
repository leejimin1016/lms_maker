package com.together.lmsalert.notification

import com.together.lmsalert.lms.model.*
import java.time.Instant
import com.together.lmsalert.ui.HomeFeed
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class DeadlinePlanTest {
    private val now = Instant.parse("2027-01-02T00:00:00Z")
    private val task = LmsAssignment(7, 1, "수학", "보고서", now.plusSeconds(7200), SubmissionState.PENDING)
    private val second = task.copy(courseId = 2)
    private val scope = deadlineScope("school", "account")
    private val labels = setOf("1시간 전", "10분 전")
    private val original = plansFor(scope, listOf(task), labels)
    private val active = original.associate { UUID.randomUUID() to it.token }

    private fun result(vararg rows: LmsAssignment) = LmsFetchResult(
        null, emptyList(), rows.toList(), emptyList(), completeCourseIds = setOf(1L)
    )

    @Test fun completionIsLocalAndScopedToSchoolAccountCourseAndAssignment() {
        val unknown = task.copy(submissionState = SubmissionState.UNKNOWN)
        val source = result(unknown, second)
        val keys = setOf(assignmentKey(scope, unknown))
        val marked = source.withCompletions(scope, keys)
        val feed = HomeFeed(marked, now.atZone(java.time.ZoneOffset.UTC))
        assertEquals(0, feed.unverified.size)
        assertEquals(listOf(second), feed.tasks.ordered)
        assertEquals(SubmissionState.UNKNOWN, feed.completed.single().submissionState)
        assertEquals(Json.encodeToString(source), Json.encodeToString(marked))
        assertEquals(source, marked.withCompletions(scope, emptySet()))
        assertEquals(source, source.withCompletions(deadlineScope("other", "account"), keys))
        assertEquals(source, source.withCompletions(deadlineScope("school", "other"), keys))
    }

    @Test fun undoRestoresOnlyFutureRemindersAndRespectsServerSubmission() {
        val keys = setOf(assignmentKey(scope, task))
        val marked = result(task).withCompletions(scope, keys)
        assertEquals(0, HomeFeed(marked, now.atZone(java.time.ZoneOffset.UTC)).tasks.size)
        val changes = reconcile(active, plansFor(scope, listOf(task), labels, keys), now)
        assertEquals(active.keys, changes.cancel.toSet())
        assertTrue(changes.enqueue.isEmpty())
        val later = now.plusSeconds(4200)
        val restored = reconcile(emptyMap(), plansFor(scope, listOf(task), labels), later)
        assertEquals(now.plusSeconds(6600), restored.enqueue.single().trigger)
        val submitted = task.copy(submissionState = SubmissionState.SUBMITTED)
        val latest = mergeDeadlines(listOf(task), result(submitted), later)
        assertTrue(plansFor(scope, latest, labels).isEmpty())
        val undone = result(submitted).withCompletions(scope, emptySet())
        assertEquals(0, HomeFeed(undone, later.atZone(java.time.ZoneOffset.UTC)).tasks.size)
    }

    @Test fun submissionRemovalAndMissingDateCancelExistingWork() {
        for (snapshot in listOf(result(task.copy(submissionState = SubmissionState.SUBMITTED)),
            result(), result(task.copy(dueAt = null)), result(task.copy(dueAt = now)))) {
            val tasks = mergeDeadlines(listOf(task), snapshot, now)
            val changes = reconcile(active, plansFor(scope, tasks, labels), now)
            assertEquals(active.keys, changes.cancel.toSet())
            assertTrue(changes.enqueue.isEmpty())
        }
    }

    @Test fun partialFetchOnlyRemovesKnownDeletions() {
        val tasks = mergeDeadlines(listOf(task, second), result(), now)
        assertEquals(listOf(second), tasks)
        assertEquals(tasks, mergeDeadlines(tasks, null, now))
        assertTrue(mergeDeadlines(tasks, result().copy(completeCalendar = true), now).isEmpty())
        val retained = plansFor(scope, tasks, labels)
        val existing = retained.associate { UUID.randomUUID() to it.token }
        assertEquals(DeadlineChanges(emptyList(), emptyList()), reconcile(existing, retained, now))
    }

    @Test fun extendingDueDateReplacesBothButRepeatedSyncDoesNothing() {
        val moved = task.copy(dueAt = now.plusSeconds(10800))
        val tasks = mergeDeadlines(listOf(task), result(moved), now)
        val desired = plansFor(scope, tasks, labels)
        val changes = reconcile(active, desired, now)
        assertEquals(active.keys, changes.cancel.toSet())
        assertEquals(listOf(now.plusSeconds(7200), now.plusSeconds(10200)), changes.enqueue.map { it.trigger })
        assertEquals(DeadlineChanges(emptyList(), emptyList()), reconcile(active, original, now))
    }

    @Test fun disablingOneTimingKeepsOtherWithoutRequeue() {
        val desired = plansFor(scope, listOf(task), setOf("10분 전"))
        val changes = reconcile(active, desired, now)
        assertEquals(listOf(active.keys.first()), changes.cancel)
        assertTrue(changes.enqueue.isEmpty())
        assertEquals(2, reconcile(active, emptyList(), now).cancel.size)
    }

    @Test fun workIdentityIncludesSchoolAccountCourseAssignmentAndTiming() {
        val tasks = listOf(task, second, task.copy(id = 8))
        val plans = listOf(scope, deadlineScope("other", "account"), deadlineScope("school", "other"))
            .flatMap { plansFor(it, tasks, labels) }
        assertEquals(18, plans.map { it.name }.distinct().size)
        assertEquals(18, plans.map { it.token }.distinct().size)
    }

    @Test fun pastTriggersAreNotRecreatedAndExtraCopiesAreRemoved() {
        val extra = UUID.randomUUID()
        val later = now.plusSeconds(3700)
        val changes = reconcile(active + (extra to original.first().token), original, later)
        assertEquals(listOf(extra), changes.cancel)
        assertTrue(changes.enqueue.isEmpty())
        assertEquals(listOf(original.last()), reconcile(emptyMap(), original, later).enqueue)
    }
}
