package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuideProgressRecorderTest {

    private class FakeStorage : GuideProgressStorage {
        val saved = mutableListOf<GuideProgress>()
        val cleared = mutableListOf<String>()

        override fun load(sessionId: String): GuideProgress? = saved.lastOrNull { it.sessionId == sessionId }

        override fun save(progress: GuideProgress) {
            saved += progress
        }

        override fun clear(sessionId: String) {
            cleared += sessionId
        }
    }

    @Test
    fun activePageWritesInProgress() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                "paged",
                listOf(
                    GuideStep("one", "", "paged", GuideMode.PAGED),
                    GuideStep("two", "", "paged", GuideMode.PAGED),
                ),
            ),
        )

        recorder.onSession(session)

        assertEquals(
            GuideProgress("paged", 1, 0, GuideProgressStatus.IN_PROGRESS, 10L),
            storage.saved.last(),
        )
    }

    @Test
    fun pageChangeUpdatesSavedIndex() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                "paged",
                listOf(
                    GuideStep("one", "", "paged", GuideMode.PAGED),
                    GuideStep("two", "", "paged", GuideMode.PAGED),
                ),
            ),
        )
        recorder.onSession(session)

        session.dispatch(GuideEvent.PagedPageChanged("paged", "one", 1L, 1))
        recorder.onSession(session)

        assertEquals(1, storage.saved.last().lastStepIndex)
        assertEquals(GuideProgressStatus.IN_PROGRESS, storage.saved.last().status)
    }

    @Test
    fun completionKeepsLastPageIndex() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                "paged",
                listOf(
                    GuideStep("one", "", "paged", GuideMode.PAGED),
                    GuideStep("two", "", "paged", GuideMode.PAGED),
                ),
            ),
        )
        recorder.onSession(session)
        session.dispatch(GuideEvent.PagedPageChanged("paged", "one", 1L, 1))
        recorder.onSession(session)

        session.dispatch(GuideEvent.Complete)
        recorder.onSession(session)

        assertEquals(GuideProgressStatus.COMPLETED, storage.saved.last().status)
        assertEquals(1, storage.saved.last().lastStepIndex)
    }

    @Test
    fun skipKeepsLastPageIndex() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start("paged", listOf(GuideStep("one", "", "paged", GuideMode.PAGED))),
        )
        recorder.onSession(session)

        session.dispatch(GuideEvent.Skip)
        recorder.onSession(session)

        assertEquals(GuideProgressStatus.SKIPPED, storage.saved.last().status)
        assertEquals(0, storage.saved.last().lastStepIndex)
    }

    @Test
    fun unchangedSnapshotIsNotRewritten() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start("paged", listOf(GuideStep("one", "", "paged", GuideMode.PAGED))),
        )

        recorder.onSession(session)
        recorder.onSession(session)
        recorder.onSession(session)

        assertEquals(1, storage.saved.size)
    }

    @Test
    fun idleSessionDoesNotWrite() {
        val storage = FakeStorage()
        val recorder = GuideProgressRecorder(storage, specVersion = 1, now = { 10L })

        recorder.onSession(GuideSession())

        assertNull(storage.saved.lastOrNull())
    }
}
