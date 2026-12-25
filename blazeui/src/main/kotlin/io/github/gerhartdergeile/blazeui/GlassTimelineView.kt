package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import java.math.BigInteger
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield

/**
 * When a [BlazeTimelineView] redraws its content, like SwiftUI's `TimelineSchedule` (iOS 15+).
 *
 * ```
 * BlazeTimelineView(BlazeTimelineSchedule.periodic(from = start, by = Duration.ofSeconds(1))) { context -> … }
 * BlazeTimelineView(BlazeTimelineSchedule.everyMinute) { context -> … }
 * BlazeTimelineView(BlazeTimelineSchedule.animation(minimumInterval = null, paused = false)) { context -> … }
 * ```
 */
sealed interface BlazeTimelineSchedule {
    companion object {
        /** SwiftUI `.periodic(from:by)`. */
        fun periodic(from: Instant, by: Duration): BlazeTimelineSchedule = PeriodicTimelineSchedule(from, by)

        /** SwiftUI `.everyMinute`. */
        val everyMinute: BlazeTimelineSchedule = EveryMinuteTimelineSchedule

        /**
         * SwiftUI `.animation(minimumInterval:paused)`: redraws at the frame (system) tick; `minimumInterval` is a
         * minimum spacing without a grid, `null` lets the system pick. `paused` stops the updates (the schedule then
         * has no entries).
         */
        fun animation(minimumInterval: Duration? = null, paused: Boolean = false): BlazeTimelineSchedule =
            AnimationTimelineSchedule(minimumInterval, paused)
    }
}

private data class PeriodicTimelineSchedule(val from: Instant, val by: Duration) : BlazeTimelineSchedule

private data object EveryMinuteTimelineSchedule : BlazeTimelineSchedule

private data class AnimationTimelineSchedule(val minimumInterval: Duration?, val paused: Boolean) : BlazeTimelineSchedule

/**
 * SwiftUI's `TimelineViewDefaultContext`: the schedule date drawing now, and the cadence the system is actually running
 * at.
 */
data class BlazeTimelineContext(val date: Instant, val cadence: BlazeCadence)

/**
 * Update cadence for [BlazeTimelineView]: [Live] (continuously), [Seconds] (about once a second), or [Minutes] (about
 * once a minute).
 */
enum class BlazeCadence { Live, Seconds, Minutes }

/** No lifecycle wiring is needed: the frame tick simply stops in the background, as on iOS. */
@Composable
fun BlazeTimelineView(
    schedule: BlazeTimelineSchedule,
    modifier: Modifier = Modifier,
    content: @Composable (context: BlazeTimelineContext) -> Unit,
) {
    val initial = remember(schedule) { timelineInitialEntry(schedule, Instant.now()) }
    var context by remember(schedule) { mutableStateOf(BlazeTimelineContext(initial, timelineCadence(schedule))) }
    LaunchedEffect(schedule) {
        val grid = timelineGrid(schedule)
        if (grid != null) {
            while (true) {
                val next = timelineNextEntry(grid, Instant.now()) ?: break
                var waitMillis = timelineDelayMillis(Instant.now(), next)
                if (waitMillis == 0L) {
                    yield()
                    waitMillis = timelineDelayMillis(Instant.now(), next)
                }
                while (waitMillis > 0L) {
                    delay(waitMillis)
                    waitMillis = timelineDelayMillis(Instant.now(), next)
                }
                context = BlazeTimelineContext(next, timelineCadence(schedule))
            }
        } else if (schedule is AnimationTimelineSchedule && !schedule.paused) {
            val anchorWall = initial
            var anchorMono: Long? = null
            var lastDeliveredMono: Long? = null
            while (true) {
                val frameMono = withFrameNanos { it }
                val firstMono = anchorMono ?: frameMono.also { anchorMono = it }
                if (timelineAnimationShouldDeliver(lastDeliveredMono, frameMono, schedule.minimumInterval)) {
                    lastDeliveredMono = frameMono
                    context = BlazeTimelineContext(anchorWall.plusNanos(frameMono - firstMono), BlazeCadence.Live)
                }
            }
        }
    }
    Box(modifier) { content(context) }
}

private const val NANOS_PER_SECOND = 1_000_000_000L
private const val NANOS_PER_MILLI = 1_000_000L
private const val MILLIS_PER_SECOND = 1_000L

internal fun timelineGrid(schedule: BlazeTimelineSchedule): Pair<Instant, Duration>? = when (schedule) {
    is PeriodicTimelineSchedule ->
        if (schedule.by.isPositive) schedule.from to schedule.by else null
    EveryMinuteTimelineSchedule -> Instant.EPOCH to Duration.ofMinutes(1)
    is AnimationTimelineSchedule -> null
}

private fun Duration.exactNanos(): BigInteger = BigInteger.valueOf(seconds)
    .multiply(BigInteger.valueOf(NANOS_PER_SECOND)).add(BigInteger.valueOf(nano.toLong()))

private fun elapsedRemainder(from: Instant, now: Instant, step: Duration): Duration {
    val elapsed = Duration.between(from, now)
    if (elapsed < step) return elapsed
    if (elapsed == step) return Duration.ZERO
    if (elapsed.seconds <= (Long.MAX_VALUE - elapsed.nano) / NANOS_PER_SECOND) {
        return Duration.ofNanos(elapsed.toNanos() % step.toNanos())
    }
    val parts = elapsed.exactNanos().mod(step.exactNanos()).divideAndRemainder(BigInteger.valueOf(NANOS_PER_SECOND))
    return Duration.ofSeconds(parts[0].toLong(), parts[1].toLong())
}

private val Duration.isPositive: Boolean get() = !isNegative && !isZero

internal fun timelineInitialEntry(schedule: BlazeTimelineSchedule, now: Instant): Instant {
    if (schedule is PeriodicTimelineSchedule && !schedule.by.isPositive) return schedule.from
    val grid = timelineGrid(schedule) ?: return now
    val (from, step) = grid
    if (now.isBefore(from)) return now
    return now.minus(elapsedRemainder(from, now, step))
}

internal fun timelineNextEntry(grid: Pair<Instant, Duration>, now: Instant): Instant? {
    val (from, step) = grid
    if (!step.isPositive) return null
    if (now.isBefore(from)) return from
    val advance = step.minus(elapsedRemainder(from, now, step))
    val remainingSeconds = Instant.MAX.epochSecond - now.epochSecond
    if (advance.seconds > remainingSeconds ||
        (advance.seconds == remainingSeconds && advance.nano > Instant.MAX.nano - now.nano)) return null
    return now.plus(advance)
}

internal fun timelineDelayMillis(now: Instant, next: Instant): Long {
    if (!next.isAfter(now)) return 0L
    val remaining = Duration.between(now, next)
    val maxWaitSeconds = 3_600L
    if (remaining.seconds >= maxWaitSeconds) return maxWaitSeconds * MILLIS_PER_SECOND
    return remaining.seconds * MILLIS_PER_SECOND + (remaining.nano + NANOS_PER_MILLI - 1) / NANOS_PER_MILLI
}

internal fun timelineCadence(schedule: BlazeTimelineSchedule): BlazeCadence = when (schedule) {
    is AnimationTimelineSchedule -> BlazeCadence.Live
    EveryMinuteTimelineSchedule -> BlazeCadence.Minutes
    is PeriodicTimelineSchedule -> when {
        schedule.by >= Duration.ofMinutes(1) -> BlazeCadence.Minutes
        schedule.by >= Duration.ofSeconds(1) -> BlazeCadence.Seconds
        schedule.by.isPositive -> BlazeCadence.Live
        else -> BlazeCadence.Seconds
    }
}

internal fun timelineAnimationShouldDeliver(
    lastDeliveredMonoNanos: Long?,
    frameMonoNanos: Long,
    minimumInterval: Duration?,
): Boolean {
    if (lastDeliveredMonoNanos == null) return true
    val minimum = minimumInterval ?: return true
    if (!minimum.isPositive) return true
    val elapsed = frameMonoNanos - lastDeliveredMonoNanos
    if (elapsed < 0L) return false
    val seconds = elapsed / NANOS_PER_SECOND
    return seconds > minimum.seconds ||
        (seconds == minimum.seconds && elapsed % NANOS_PER_SECOND >= minimum.nano)
}
