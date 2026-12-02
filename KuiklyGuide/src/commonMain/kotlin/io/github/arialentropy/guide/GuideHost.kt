package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideEvent
import io.github.arialentropy.guide.core.GuideFrame
import io.github.arialentropy.guide.core.GuideGeometry
import io.github.arialentropy.guide.core.GuideHole
import io.github.arialentropy.guide.core.GuideHoleShape
import io.github.arialentropy.guide.core.GuideSessionSource
import io.github.arialentropy.guide.core.GuideSessionStore

import com.tencent.kuikly.core.base.ViewRef
import com.tencent.kuikly.core.layout.Frame
import com.tencent.kuikly.core.timer.setTimeout

class GuideHost(
    private val pagerId: String,
    private val pageScope: String,
    private val page: () -> GuideFrame,
    private val store: GuideSessionSource = GuideSessionStore,
    private val sessionId: String? = null,
    private val timeoutMs: Long = 5_000L,
    private val isOverlayVisible: () -> Boolean = { true },
    private val isTargetVisible: () -> Boolean = { true },
    private val onSkip: () -> Unit = { store.dispatch(GuideEvent.Skip) },
    private val handleBack: () -> Boolean = { onSkip(); true },
    private val scheduler: (String, Long, () -> Unit) -> Unit = { id, delay, block ->
        setTimeout(id, delay.toInt()) { block() }
    },
) {
    private data class Anchor(
        val ref: ViewRef<*>,
        val shape: GuideHoleShape,
        val padding: Float,
        val layoutFrame: Frame? = null,
    )

    private data class Target(
        val id: String,
        val sessionId: String,
        val stepId: String,
        val generation: Long,
    )

    private val anchors = mutableMapOf<String, Anchor>()
    private var unsubscribe: (() -> Unit)? = null
    private var activeTarget: Target? = null
    private var publishedFrame: GuideFrame? = null
    private var timeoutEpoch = 0L
    private var timeoutArmed = false
    private var destroyed = false

    var onChanged: (() -> Unit)? = null

    private val ownsSession: Boolean
        get() = sessionId == null || sessionId == store.session.sessionId

    private val showsTarget: Boolean
        get() = ownsSession && isTargetVisible() && store.session.showsTarget &&
            store.session.currentStep?.pageScope == pageScope

    val showsOverlay: Boolean
        get() = ownsSession && isOverlayVisible() && store.session.showsTarget &&
            store.session.currentStep?.pageScope == pageScope

    val hole: GuideHole?
        get() {
            if (!showsTarget) return null
            val frame = store.session.targetFrame ?: return null
            val anchor = anchors[activeTarget?.id] ?: return null
            return GuideHole(frame, anchor.shape, anchor.padding)
        }

    fun registerAnchor(
        id: String,
        ref: ViewRef<*>,
        shape: GuideHoleShape,
        padding: Float,
    ) {
        if (destroyed) return
        anchors[id] = Anchor(ref, shape, padding)
        refreshTarget()
    }

    fun unregisterAnchor(id: String) {
        if (destroyed) return
        anchors.remove(id)
        val target = activeTarget
        if (target?.id == id && currentTarget()?.id == id) {
            store.dispatch(
                GuideEvent.TargetLost(target.sessionId, target.stepId, target.generation),
            )
        }
    }

    fun onAnchorLayoutChanged(id: String, frame: Frame?) {
        if (destroyed) return
        val anchor = anchors[id] ?: return
        if (frame != null) anchors[id] = anchor.copy(layoutFrame = frame)
        if (activeTarget?.id != id) return
        val view = anchor.ref.view ?: return
        val source = frame ?: anchor.layoutFrame ?: view.frame
        if (source.width <= 0f || source.height <= 0f) {
            handleMissingFrame()
            return
        }
        val converted = view.convertFrame(source, null)
        publishFrame(
            GuideFrame(
                x = converted.x,
                y = converted.y,
                width = converted.width,
                height = converted.height,
            ),
        )
    }

    fun onAnchorDisappeared(id: String) {
        unregisterAnchor(id)
    }

    fun onPageAppeared() {
        if (destroyed || !ownsSession) return
        if (unsubscribe == null) {
            unsubscribe = store.observe {
                if (!destroyed && ownsSession) refresh()
            }
        } else {
            refresh()
        }
    }

    fun refresh() {
        if (destroyed || !ownsSession) return
        refreshTarget()
        onChanged?.invoke()
    }

    fun onPageWillDestroy() {
        if (destroyed) return
        destroyed = true
        timeoutEpoch++
        timeoutArmed = false
        unsubscribe?.invoke()
        unsubscribe = null
        anchors.clear()
        activeTarget = null
        publishedFrame = null
        onChanged = null
    }

    fun onBackPressed(): Boolean {
        if (destroyed || !ownsSession || !showsOverlay) return false
        return handleBack()
    }

    private fun refreshTarget() {
        if (destroyed || !ownsSession) return
        val target = currentTarget()
        if (target == null) {
            clearTarget()
            return
        }
        if (activeTarget != target) {
            activeTarget = target
            publishedFrame = null
            timeoutArmed = false
            armTimeout(target)
        }
        val anchor = anchors[target.id]
        val view = anchor?.ref?.view
        val source = anchor?.layoutFrame ?: view?.frame
        if (view == null || source == null || source.width <= 0f || source.height <= 0f) {
            handleMissingFrame()
            return
        }
        val converted = view.convertFrame(source, null)
        publishFrame(
            GuideFrame(
                x = converted.x,
                y = converted.y,
                width = converted.width,
                height = converted.height,
            ),
        )
    }

    private fun publishFrame(frame: GuideFrame) {
        val target = activeTarget ?: return
        val anchor = anchors[target.id] ?: return
        val geometry = GuideGeometry.hitRegions(page(), GuideHole(frame, anchor.shape, anchor.padding))
        if (geometry is GuideGeometry.Invalid) {
            publishedFrame = null
            store.dispatch(
                GuideEvent.TargetLost(target.sessionId, target.stepId, target.generation),
            )
            return
        }
        if (publishedFrame == frame) return
        publishedFrame = frame
        timeoutEpoch++
        timeoutArmed = false
        store.dispatch(
            GuideEvent.TargetReady(target.sessionId, target.stepId, target.generation, frame),
        )
    }

    private fun handleMissingFrame() {
        val target = activeTarget ?: return
        if (publishedFrame != null) {
            publishedFrame = null
            store.dispatch(
                GuideEvent.TargetLost(target.sessionId, target.stepId, target.generation),
            )
        } else {
            armTimeout(target)
        }
    }

    private fun armTimeout(target: Target) {
        if (timeoutArmed) return
        timeoutArmed = true
        val epoch = ++timeoutEpoch
        scheduler(pagerId, timeoutMs) {
            if (!destroyed && activeTarget == target && timeoutEpoch == epoch) {
                timeoutArmed = false
                store.dispatch(
                    GuideEvent.TargetTimeout(target.sessionId, target.stepId, target.generation),
                )
            }
        }
    }

    private fun clearTarget() {
        if (activeTarget == null) return
        activeTarget = null
        publishedFrame = null
        timeoutEpoch++
        timeoutArmed = false
    }

    private fun currentTarget(): Target? {
        if (!showsTarget) return null
        val session = store.session
        val step = session.currentStep ?: return null
        return Target(step.targetId, session.sessionId, step.id, session.generation)
    }
}
