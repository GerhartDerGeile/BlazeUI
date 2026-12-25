package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One symbol effect, as SwiftUI's `SymbolEffect` cases: [Bounce], [Pulse] and [Scale] in this first step, each with
 * only the chaining properties iOS gives that effect — [BlazeBounceSymbolEffect]/[BlazeScaleSymbolEffect] carry
 * `.up`/`.down` plus `.byLayer`/`.wholeSymbol`, [BlazePulseSymbolEffect] only `.byLayer`/`.wholeSymbol`. The copies
 * carry only those config flags.
 *
 * Blaze limit: Blaze symbols have no layer model, so `.byLayer` draws exactly like `.wholeSymbol` (the flag is kept so
 * SwiftUI code ports unchanged). Disappear/Appear are transition forms, not this modifier's.
 */
open class BlazeSymbolEffect internal constructor(
    internal val kind: Kind,
    internal val direction: Direction,
    internal val byLayerFlag: Boolean,
) {
    internal enum class Kind { Bounce, Pulse, Scale }
    internal enum class Direction { Default, Up, Down }

    /** SwiftUI `.byLayer`: layers animate one by one. In Blaze without a layer model this draws
     * like [wholeSymbol]; the flag is carried so the call ports unchanged. */
    open val byLayer: BlazeSymbolEffect get() = BlazeSymbolEffect(kind, direction, true)

    /** SwiftUI `.wholeSymbol`: all layers animate together — Blaze's drawing (no layer model). */
    open val wholeSymbol: BlazeSymbolEffect get() = BlazeSymbolEffect(kind, direction, false)

    override fun equals(other: Any?): Boolean =
        other is BlazeSymbolEffect && kind == other.kind && direction == other.direction &&
            byLayerFlag == other.byLayerFlag

    override fun hashCode(): Int = 31 * kind.hashCode() + 7 * direction.hashCode() + byLayerFlag.hashCode()

    override fun toString(): String =
        "BlazeSymbolEffect.$kind" + when (direction) {
            Direction.Up -> ".up"; Direction.Down -> ".down"; Direction.Default -> ""
        } + if (byLayerFlag) ".byLayer" else ""

    companion object {
        /** SwiftUI `.bounce`: a damped spring scale pulse (discrete and indefinite in iOS). */
        val Bounce = BlazeBounceSymbolEffect(Direction.Default, false)

        /**
         * SwiftUI `.pulse`: the opacity dips and returns (discrete and indefinite in iOS). No `.up`/`.down` — the SDK
         * declares none for pulse.
         */
        val Pulse = BlazePulseSymbolEffect(Direction.Default, false)

        /**
         * SwiftUI `.scale`: scales up/down while active (indefinite only in iOS; the discrete form below ignores it, as
         * SwiftUI has no discrete scale).
         */
        val Scale = BlazeScaleSymbolEffect(Direction.Default, false)
    }
}

/** SwiftUI `BounceSymbolEffect`: `.up`/`.down` direction plus `.byLayer`/`.wholeSymbol`. */
class BlazeBounceSymbolEffect internal constructor(
    direction: Direction,
    byLayerFlag: Boolean,
) : BlazeSymbolEffect(Kind.Bounce, direction, byLayerFlag) {
    /** SwiftUI `.up`: the bounce grows first. */
    val up: BlazeBounceSymbolEffect get() = BlazeBounceSymbolEffect(Direction.Up, byLayerFlag)

    /** SwiftUI `.down`: the bounce shrinks first. */
    val down: BlazeBounceSymbolEffect get() = BlazeBounceSymbolEffect(Direction.Down, byLayerFlag)

    override val byLayer: BlazeBounceSymbolEffect get() = BlazeBounceSymbolEffect(direction, true)
    override val wholeSymbol: BlazeBounceSymbolEffect get() = BlazeBounceSymbolEffect(direction, false)
}

/**
 * SwiftUI `PulseSymbolEffect`: only `.byLayer`/`.wholeSymbol` — no `.up`/`.down` in the SDK, so Blaze offers none
 * either.
 */
class BlazePulseSymbolEffect internal constructor(
    direction: Direction,
    byLayerFlag: Boolean,
) : BlazeSymbolEffect(Kind.Pulse, direction, byLayerFlag) {
    override val byLayer: BlazePulseSymbolEffect get() = BlazePulseSymbolEffect(direction, true)
    override val wholeSymbol: BlazePulseSymbolEffect get() = BlazePulseSymbolEffect(direction, false)
}

/** SwiftUI `ScaleSymbolEffect`: `.up`/`.down` direction plus `.byLayer`/`.wholeSymbol`. */
class BlazeScaleSymbolEffect internal constructor(
    direction: Direction,
    byLayerFlag: Boolean,
) : BlazeSymbolEffect(Kind.Scale, direction, byLayerFlag) {
    /** SwiftUI `.up`: scales up while active. */
    val up: BlazeScaleSymbolEffect get() = BlazeScaleSymbolEffect(Direction.Up, byLayerFlag)

    /** SwiftUI `.down`: scales down while active. */
    val down: BlazeScaleSymbolEffect get() = BlazeScaleSymbolEffect(Direction.Down, byLayerFlag)

    override val byLayer: BlazeScaleSymbolEffect get() = BlazeScaleSymbolEffect(direction, true)
    override val wholeSymbol: BlazeScaleSymbolEffect get() = BlazeScaleSymbolEffect(direction, false)
}

/**
 * SwiftUI's `SymbolEffectOptions`: [Default], [Speed] (the instance form `speed` returns a copy, like SwiftUI's
 * `.speed(_)`), [NonRepeating], and the iOS-18 repeat behaviours as [Periodic]/[Continuous] (the deprecated
 * `.repeating`/`.repeat(count)` of iOS 17 are deliberately not re-added; `.periodic` without a count repeats without
 * end).
 */
class BlazeSymbolEffectOptions internal constructor(
    internal val speedFactor: Double,
    internal val repeatKind: RepeatKind,
    internal val repeatCount: Int?,
    internal val repeatDelaySeconds: Double,
) {
    internal enum class RepeatKind { Default, None, Periodic, Continuous }

    /**
     * SwiftUI's instance `speed(_)`: a copy running at [factor]× tempo. Blaze clamps out-of-range factors to [0.5,
     * 2.0]. A `Double.NaN` factor leaves these options unchanged.
     */
    fun speed(factor: Double): BlazeSymbolEffectOptions {
        if (factor.isNaN()) return this
        return BlazeSymbolEffectOptions(factor.coerceIn(0.5, 2.0), repeatKind, repeatCount, repeatDelaySeconds)
    }

    /** SwiftUI's instance `repeat(_)` (iOS 18): a copy with this repeat behaviour. */
    fun repeat(behavior: RepeatBehavior): BlazeSymbolEffectOptions = when (behavior) {
        RepeatBehavior.Continuous ->
            BlazeSymbolEffectOptions(speedFactor, RepeatKind.Continuous, null, 0.0)
        is RepeatBehavior.Periodic ->
            BlazeSymbolEffectOptions(speedFactor, RepeatKind.Periodic, behavior.count, behavior.delaySeconds ?: 0.0)
    }

    /** SwiftUI's instance `nonRepeating`: a copy that plays once. */
    val nonRepeating: BlazeSymbolEffectOptions
        get() = BlazeSymbolEffectOptions(speedFactor, RepeatKind.None, null, 0.0)

    override fun equals(other: Any?): Boolean = other is BlazeSymbolEffectOptions &&
        speedFactor == other.speedFactor && repeatKind == other.repeatKind &&
        repeatCount == other.repeatCount && repeatDelaySeconds == other.repeatDelaySeconds

    override fun hashCode(): Int =
        listOf(speedFactor, repeatKind, repeatCount, repeatDelaySeconds).hashCode()

    override fun toString(): String =
        "BlazeSymbolEffectOptions(speed=$speedFactor, repeat=$repeatKind, count=$repeatCount, delay=$repeatDelaySeconds)"

    /** SwiftUI `SymbolEffectOptions.RepeatBehavior`. */
    sealed class RepeatBehavior {
        /**
         * `.periodic(count:delay)`: play again after [delaySeconds] (null = no pause); a null [count] repeats without
         * end (the old `.repeating`).
         */
        class Periodic(val count: Int? = null, val delaySeconds: Double? = null) : RepeatBehavior() {
            init {
                require(count == null || count >= 1) { "periodic count must be at least 1" }
                require(delaySeconds == null || delaySeconds >= 0.0) { "periodic delay must not be negative" }
            }
        }

        /**
         * `.continuous`: intro, repeating body, outro where the system has one (iOS header); Blaze treats the body as
         * endless repetition, as for [Periodic] without count.
         */
        data object Continuous : RepeatBehavior()
    }

    companion object {
        /** SwiftUI `.default`: factor 1.0, no repetition named. The `value` form then plays once, the
         * `isActive` form goes on for as long as it is active; [NonRepeating] plays once in both. */
        val Default = BlazeSymbolEffectOptions(1.0, RepeatKind.Default, null, 0.0)

        /** SwiftUI `.nonRepeating`: play once. */
        val NonRepeating = BlazeSymbolEffectOptions(1.0, RepeatKind.None, null, 0.0)

        /** SwiftUI `.continuous` as options (today's spelling is `.repeat(.continuous)`). */
        val Continuous = BlazeSymbolEffectOptions(1.0, RepeatKind.Continuous, null, 0.0)

        /** SwiftUI `.speed(_)`. */
        fun Speed(factor: Double): BlazeSymbolEffectOptions = Default.speed(factor)

        /** SwiftUI `.repeat(.periodic(count:delay))` as options. */
        fun Periodic(count: Int? = null, delay: Double? = null): BlazeSymbolEffectOptions =
            Default.repeat(RepeatBehavior.Periodic(count, delay))
    }
}

/**
 * SwiftUI's environment value behind `.symbolEffectsRemoved(_)`: while true, symbol effects in this subtree do not run.
 * Hand-set it (or use [Modifier.symbolEffectsRemoved]) on a container to switch a whole subtree off.
 */
val LocalBlazeSymbolEffectsRemoved = androidx.compose.runtime.compositionLocalOf { false }

internal val ModifierLocalSymbolEffectsRemoved =
    modifierLocalOf<Boolean?> { null }

/**
 * SwiftUI `.symbolEffectsRemoved(_)` (default true): no symbol effect runs in this subtree — the accessibility
 * off-switch. Apply it on the container (or before [symbolEffect] on the same element); the nearest provider wins, as
 * with Blaze's other environment modifiers.
 */
fun Modifier.symbolEffectsRemoved(isEnabled: Boolean = true): Modifier =
    this.modifierLocalProvider(ModifierLocalSymbolEffectsRemoved) { isEnabled }

internal class SymbolEffectsRemovedRead {
    var removed: Boolean? by mutableStateOf(null)
    val consumer: Modifier = Modifier.modifierLocalConsumer {
        removed = ModifierLocalSymbolEffectsRemoved.current
    }
}

@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun currentSymbolEffectsRemoved(read: SymbolEffectsRemovedRead): Boolean =
    read.removed ?: LocalBlazeSymbolEffectsRemoved.current

internal const val BOUNCE_OMEGA = 11.25f
internal const val BOUNCE_ZETA = 0.39f
internal const val BOUNCE_AMPLITUDE = 0.44f

internal fun bounceOffset(tSeconds: Float): Float =
    if (tSeconds <= 0f) 0f
    else BOUNCE_AMPLITUDE * sin(BOUNCE_OMEGA * tSeconds) *
        exp(-BOUNCE_ZETA * BOUNCE_OMEGA * tSeconds)

internal const val BOUNCE_DURATION_SECONDS = 1.0f

internal const val PULSE_PERIOD_MILLIS = 2000
internal const val PULSE_MIN_ALPHA = 0.3f

internal fun easeInOutShape(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

internal fun pulseAlphaAt(phase: Float): Float {
    val p = ((phase % 1f) + 1f) % 1f
    return if (p < 0.5f) 1f + (PULSE_MIN_ALPHA - 1f) * easeInOutShape(p * 2f)
    else PULSE_MIN_ALPHA + (1f - PULSE_MIN_ALPHA) * easeInOutShape((p - 0.5f) * 2f)
}

internal const val SCALE_UP_PLATEAU = 1.25f
internal const val SCALE_DOWN_PLATEAU = 0.75f
internal const val SCALE_TRANSITION_SECONDS = 0.25f

internal fun scalePlateau(direction: BlazeSymbolEffect.Direction): Float = when (direction) {
    BlazeSymbolEffect.Direction.Down -> SCALE_DOWN_PLATEAU
    else -> SCALE_UP_PLATEAU
}

internal class SymbolEffectState {
    var effectScale by mutableFloatStateOf(1f)
    var effectAlpha by mutableFloatStateOf(1f)
    fun rest() { effectScale = 1f; effectAlpha = 1f }
}

private object UnsetValue

/**
 * SwiftUI's discrete form `.symbolEffect(_:options:value)`: [effect] fires on every change of [value] (never on the
 * first value), in the graphics of the element — bounce scales around its centre, pulse dips its opacity. Options scale
 * the tempo ([BlazeSymbolEffectOptions.speed]) and repetition ([BlazeSymbolEffectOptions.Periodic] replays after its
 * delay; [BlazeSymbolEffectOptions.Continuous] replays endlessly). [BlazeSymbolEffect.Scale] has no discrete form in
 * SwiftUI and is ignored here.
 *
 * ```
 * BlazeSymbolView(BlazeSymbol.StarFill, Modifier.symbolEffect(BlazeSymbolEffect.Bounce.wholeSymbol, value = tick))
 * ```
 *
 * Note the named `value =` (SwiftUI's label): a positional Boolean third argument would collide
 * with the `isActive` form below. Applied to a [BlazeSymbolView] it effects the symbol, as
 * SwiftUI effects the `Image` — the modifier is the view's own `modifier` parameter.
 */
fun <T> Modifier.symbolEffect(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions = BlazeSymbolEffectOptions.Default,
    value: T,
): Modifier = composed {
    val read = remember { SymbolEffectsRemovedRead() }
    val removed = currentSymbolEffectsRemoved(read)
    val state = discreteSymbolEffectState(effect, options, value, removed)
    this.then(read.consumer).graphicsLayer {
        scaleX = state.effectScale; scaleY = state.effectScale; alpha = state.effectAlpha
    }
}

@Composable
internal fun <T> discreteSymbolEffectState(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions,
    value: T,
    removed: Boolean,
): SymbolEffectState {
    val state = remember(effect, options) { SymbolEffectState() }
    var lastValue by remember(effect.kind) { mutableStateOf<Any?>(UnsetValue) }
    androidx.compose.runtime.LaunchedEffect(value, removed, effect, options) {
        if (removed) {
            state.rest()
            lastValue = value
            return@LaunchedEffect
        }
        if (lastValue === UnsetValue) { lastValue = value; return@LaunchedEffect }
        if (lastValue == value) return@LaunchedEffect
        lastValue = value
        if (effect.kind == BlazeSymbolEffect.Kind.Scale) return@LaunchedEffect
        runEffectRuns(effect, options, indefinite = false, state)
    }
    return state
}

/**
 * SwiftUI's indefinite form `.symbolEffect(_:options:isActive)`: [effect] runs while [isActive] and rests
 * (scale/opacity back at 1) while not. Pulse and bounce repeat for as long as they are active, also with the default
 * options. [BlazeSymbolEffectOptions.Periodic] with a count plays exactly `count` times (with the periodic delay
 * between runs) and then rests while still active; [BlazeSymbolEffectOptions.NonRepeating] plays once. Scale grows to
 * its plateau while active and shrinks back.)
 *
 * ```
 * BlazeSymbolView(BlazeSymbol.HeartFill,
 *     Modifier.symbolEffect(BlazeSymbolEffect.Pulse.wholeSymbol, BlazeSymbolEffectOptions.Periodic(), isActive = on))
 * ```
 */
fun Modifier.symbolEffect(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions = BlazeSymbolEffectOptions.Default,
    isActive: Boolean = true,
): Modifier = composed {
    val read = remember { SymbolEffectsRemovedRead() }
    val removed = currentSymbolEffectsRemoved(read)
    val state = indefiniteSymbolEffectState(effect, options, isActive, removed)
    this.then(read.consumer).graphicsLayer {
        scaleX = state.effectScale; scaleY = state.effectScale; alpha = state.effectAlpha
    }
}

@Composable
internal fun indefiniteSymbolEffectState(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions,
    isActive: Boolean,
    removed: Boolean,
): SymbolEffectState {
    val state = remember(effect.kind) { SymbolEffectState() }
    androidx.compose.runtime.LaunchedEffect(isActive, removed, effect, options) {
        if (!isActive || removed) {
            animateRest(state, options)
            return@LaunchedEffect
        }
        when (effect.kind) {
            BlazeSymbolEffect.Kind.Scale ->
                animateScaleTo(scalePlateau(effect.direction), options, state)
            BlazeSymbolEffect.Kind.Pulse, BlazeSymbolEffect.Kind.Bounce ->
                runEffectRuns(effect, options, indefinite = true, state)
        }
    }
    return state
}

private suspend fun runEffectRuns(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions,
    indefinite: Boolean,
    state: SymbolEffectState,
) {
    val total = repeatTotal(options, indefinite)
    val motion = coroutineContext[MotionDurationScale]
    if (motion?.scaleFactor == 0f) {
        state.rest()
        if (total != null) return
    }
    runCycles(total, repeatGapMillis(options)) {
        if (total == null && motion?.scaleFactor == 0f) snapshotFlow { motion.scaleFactor }.first { it > 0f }
        playOnce(effect, options, state)
    }
}

internal fun repeatGapMillis(options: BlazeSymbolEffectOptions): Long =
    (options.repeatDelaySeconds * 1000).roundToInt().toLong()

internal fun repeatTotal(options: BlazeSymbolEffectOptions, indefinite: Boolean): Int? = when (options.repeatKind) {
    BlazeSymbolEffectOptions.RepeatKind.Default -> if (indefinite) null else 1
    BlazeSymbolEffectOptions.RepeatKind.None -> 1
    BlazeSymbolEffectOptions.RepeatKind.Continuous -> null
    BlazeSymbolEffectOptions.RepeatKind.Periodic -> options.repeatCount
}

internal suspend fun runCycles(total: Int?, gapMillis: Long, playCycle: suspend () -> Unit) {
    var run = 0
    while (total == null || run < total) {
        playCycle()
        run++
        if (total != null && run >= total) break
        if (gapMillis > 0) delay(gapMillis)
    }
}

private suspend fun playOnce(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions,
    state: SymbolEffectState,
) {
    when (effect.kind) {
        BlazeSymbolEffect.Kind.Bounce -> playBounce(effect, options, state)
        BlazeSymbolEffect.Kind.Pulse -> playPulseCycle(options, state)
        BlazeSymbolEffect.Kind.Scale -> Unit
    }
}

private suspend fun playFrames(seconds: Float, options: BlazeSymbolEffectOptions, draw: (Float) -> Unit) {
    val motion = coroutineContext[MotionDurationScale]
    val speed = options.speedFactor.toFloat()
    var last = -1L
    var time = 0f
    while (time < seconds) {
        withFrameNanos { now ->
            val scale = motion?.scaleFactor ?: 1f
            val step = if (last < 0L) 0f else (now - last) / 1e9f * speed
            last = now
            time = if (scale == 0f) seconds else (time + step / scale).coerceAtMost(seconds)
            draw(time)
        }
    }
}

private suspend fun playBounce(
    effect: BlazeSymbolEffect,
    options: BlazeSymbolEffectOptions,
    state: SymbolEffectState,
) {
    val sign = if (effect.direction == BlazeSymbolEffect.Direction.Down) -1f else 1f
    playFrames(BOUNCE_DURATION_SECONDS, options) { t ->
        state.effectScale = if (t >= BOUNCE_DURATION_SECONDS) 1f else 1f + sign * bounceOffset(t)
    }
}

private suspend fun playPulseCycle(
    options: BlazeSymbolEffectOptions,
    state: SymbolEffectState,
) {
    val period = PULSE_PERIOD_MILLIS / 1000f
    playFrames(period, options) { t -> state.effectAlpha = pulseAlphaAt(t / period) }
}

private suspend fun animateScaleTo(
    plateau: Float,
    options: BlazeSymbolEffectOptions,
    state: SymbolEffectState,
) {
    val from = state.effectScale
    if (from == plateau) return
    playFrames(SCALE_TRANSITION_SECONDS, options) { t ->
        state.effectScale = from + (plateau - from) * easeInOutShape(t / SCALE_TRANSITION_SECONDS)
    }
}

private suspend fun animateRest(
    state: SymbolEffectState,
    options: BlazeSymbolEffectOptions,
) {
    if (state.effectScale == 1f && state.effectAlpha == 1f) return
    val fromScale = state.effectScale
    val fromAlpha = state.effectAlpha
    playFrames(SCALE_TRANSITION_SECONDS, options) { t ->
        val k = easeInOutShape(t / SCALE_TRANSITION_SECONDS)
        state.effectScale = fromScale + (1f - fromScale) * k
        state.effectAlpha = fromAlpha + (1f - fromAlpha) * k
    }
    state.rest()
}
