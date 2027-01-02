package com.lumera.app.assist

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * How it moves in each act. An act only says what the body strives for at a moment; [Buddy]'s
 * springs do the rest. Every act is built the same way, as good hand-drawn ones are: it gathers
 * itself, does the thing, goes a little too far, settles, and is glad of it. Its hands are only
 * there while they have something to do.
 */
internal object BuddyMoves {
    private const val TAU = 2 * PI.toFloat()
    /** Lower down, where something is to have room over it. */
    const val ROOMY = 0.35f
    /** Seconds from one shake of the snow to the next. */
    const val SNOW = 5.4f
    /** From one flash to the next. */
    const val STORM = 4.2f
    /** From one cloud on its head to the next. */
    const val CLOUD = 6.4f
    /** One step of its dance. */
    const val BEAT = 0.48f

    /** 0, up between [a] and [b], there, and down again between [c] and [d]. */
    fun hold(a: Float, b: Float, c: Float, d: Float, x: Float) = smooth(a, b, x) * (1f - smooth(c, d, x))

    private fun Aim.left(k: Float, x: Float, y: Float) { handL = k; lx = x; ly = y }
    private fun Aim.right(k: Float, x: Float, y: Float) { handR = k; rx = x; ry = y }
    private fun Aim.both(k: Float, x: Float, y: Float) { left(k, -x, y); right(k, x, y) }

    fun moves(a: Act, s: Float, level: Float, g: Aim) {
        when (a) {
            Act.Rest -> Unit
            // it lets go of the edge, stops with a bounce, opens its eyes and looks at you
            Act.Enter -> { g.open = if (s < 0.28f) 0f else 1f; g.wide = bump(0.28f, 0.8f, s) * 0.9f; g.tall = 1f + 0.35f * bump(0f, 0.22f, s); g.glow = 0.35f + 0.5f * bump(0.25f, 0.8f, s); g.lookY = 0.25f * bump(0.2f, 0.6f, s); g.mouth = 0.45f * bump(0.26f, 0.5f, s) }
            Act.Leave -> { val up = s > 0.45f; g.right(hold(0f, 0.08f, 0.34f, 0.42f, s), 1.02f + 0.13f * sin(s * 26f), -0.42f); g.lean = 0.16f * (1f - smooth(0.28f, 0.40f, s)); g.smile = 1f; g.tall = if (s < 0.30f) 1f else if (!up) 0.68f else 1.34f; g.lookY = if (s < 0.3f) 0f else -0.9f; g.wide = if (up) 0.6f else 0f; g.mouth = 0.5f * hold(0.02f, 0.10f, 0.22f, 0.30f, s); if (up) { val u = ((s - 0.45f) / 0.24f).coerceIn(0f, 1f); g.y = -4.8f * u * u; g.hard = 4f } }
            // a hand behind its ear, leaning in: every word moves it
            Act.Listen -> { val over = if (s % 9f > 4.6f) 1f else 0f; g.wide = 0.55f + level * 0.5f; g.stir = 0.04f + level * 0.50f; g.tall = 1.02f + level * 0.09f; g.glow = 0.55f + level * 0.7f; g.size = 1.03f + level * 0.05f; g.lookY = 0.06f; g.lookX = 0.22f - 0.30f * over; g.lean = 0.20f - 0.14f * over + 0.05f * sin(s * 0.9f); g.smile = 0.7f; g.mouth = 0.10f * level; g.right(smooth(0.05f, 0.25f, s), 0.90f, -0.30f - 0.05f * level) }
            // a hand at its chin, its eyes up in the corner; then the other corner
            Act.Think -> { val k = s % 5.2f; val hm = hold(3.9f, 4.05f, 4.8f, 5.0f, k); val side = if (k < 2.1f) 1f else -1f; g.lookX = 0.80f * side * (1f - hm); g.lookY = -0.78f * (1f - hm); g.lean = 0.15f * side; g.smile = 0.45f; g.odd = 0.55f * side; g.aside = -side; g.open = if (hm > 0.5f) 0f else 1f; g.glow = 0.5f + 0.2f * sin(s * 5f); g.right(smooth(0.05f, 0.25f, s), 0.36f, 0.70f - 0.06f * max(0f, sin(s * 8.5f))); g.finger = 0.75f * smooth(0.1f, 0.3f, s); g.stir = 0.05f; g.tall = 1f - 0.05f * hm }
            Act.Talk -> { val w = talk(s); g.tall = 1f + 0.06f * w; g.glow = 0.45f + 0.5f * w; g.lookY = 0.02f - 0.08f * w; g.lean = 0.14f * sin(s * 1.7f); g.smile = 0.9f; val k = (s * 0.42f) % 1f; g.happy = if (k > 0.80f) 1f else 0f; val b = sin(s * 3.1f); g.left(smooth(0.1f, 0.3f, s), -0.90f, 0.30f - 0.22f * max(0f, b)); g.right(smooth(0.1f, 0.3f, s), 0.90f, 0.30f - 0.22f * max(0f, -b)) }
            // right away: a nod and a small thumb
            Act.Nod -> { g.y = -0.20f * bump(0.30f, 0.56f, s); g.tall = 1f - 0.13f * bump(0.05f, 0.30f, s) + 0.08f * bump(0.28f, 0.5f, s) - 0.12f * bump(0.56f, 0.74f, s); g.lookY = 0.7f * bump(0.05f, 0.34f, s); g.wink = hold(0.34f, 0.42f, 0.90f, 1.0f, s); g.smile = 1.1f; g.mouth = 0.35f * hold(0.32f, 0.42f, 0.7f, 0.85f, s); g.right(hold(0.18f, 0.32f, 0.98f, 1.18f, s), 1.02f, 0.06f - 0.10f * bump(0.34f, 0.56f, s)); g.finger = smooth(0.24f, 0.36f, s); g.lean = 0.14f * hold(0.25f, 0.4f, 0.95f, 1.15f, s) }

            // it reaches over the edge, pulls a clock down by its thread, winds it, and pats it where it stays
            Act.Timer, Act.Alarm -> {
                val test = a == Act.Alarm
                g.tall = 1f + 0.24f * bump(0.02f, 0.40f, s) - 0.10f * bump(0.44f, 0.66f, s)
                val wind = smooth(0.72f, 1.34f, s) * TAU
                when {
                    s < 0.42f -> g.right(1f, 0.82f, -1.05f)
                    s < 0.72f -> g.right(1f, 1.02f, -0.15f)
                    s < 1.36f -> g.right(1f, 1.62f + 0.42f * sin(wind), -0.05f - 0.42f * cos(wind))
                    // (an alarm is tried once: louder than it thought, and hushed)
                    test && s < 1.68f -> g.both(1f, 0.92f, -0.50f)
                    test && s < 2.20f -> { g.right(1f, 1.22f, -0.02f); g.finger = 1f }
                    s < 1.85f -> g.right(1f, 1.35f, 0.05f)
                    s < 2.22f -> g.right(1f, 1.60f, -0.30f + 0.12f * abs(sin((s - 1.85f) * 9f)))
                    else -> g.right(0f, 0.9f, 0.3f)
                }
                g.lookX = if (s < 0.45f) 0.45f else if (s < 0.72f) 0.8f else if (s < 1.35f) 0.72f + 0.26f * sin(wind) else if (s < 2.35f) 0.9f else 0f
                g.lookY = if (s < 0.45f) -0.95f else if (s < 0.72f) 0f else if (s < 1.35f) -0.26f * cos(wind) else 0f
                g.lean = 0.22f * hold(0.5f, 0.8f, 1.5f, 1.9f, s)
                g.mouth = if (s in 0.72f..1.34f) 0.22f else 0f; g.smile = if (s in 0.72f..1.34f) 0.1f else 1f
                if (test) { val jump = bump(1.36f, 1.64f, s); g.y = -0.30f * jump; g.wide = 0.9f * hold(1.36f, 1.42f, 1.62f, 1.75f, s); g.mouth += 0.6f * hold(1.36f, 1.42f, 1.60f, 1.70f, s) + 0.14f * hold(1.72f, 1.78f, 2.1f, 2.2f, s); g.lean -= 0.3f * jump; g.smile = if (s in 1.36f..2.2f) 0.1f else g.smile; g.wink = hold(2.28f, 2.36f, 2.60f, 2.70f, s) }
                else { g.x = 0.18f * bump(1.30f, 1.70f, s); g.happy = if (s in 2.25f..2.55f) 1f else 0f }
            }
            // a slip of paper comes down; it is read, folded and eaten, to be kept
            Act.Remind -> {
                // (taken by its edges, read, folded, swallowed; it goes down, and is a small bell that shines in there)
                val eat = smooth(0.94f, 1.12f, s); val pat = if (s in 1.72f..2.38f) abs(sin((s - 1.72f) / 0.66f * 3 * PI.toFloat())) else 0f
                g.lookX = if (s < 0.5f) 0.35f else if (s < 0.92f) -0.45f + 0.9f * Buddy.frac((s - 0.5f) * 4.6f) else 0f; g.lookY = if (s < 0.5f) -0.8f + 1.5f * smooth(0.15f, 0.5f, s) else if (s < 0.95f) 0.75f else if (s in 1.2f..1.55f) 0.6f else 0f
                g.tall = 1f + 0.10f * bump(0f, 0.3f, s) + 0.12f * bump(0.96f, 1.16f, s) - 0.18f * bump(1.14f, 1.42f, s)
                val back = smooth(1.08f, 1.18f, s); if (s < 1.5f) g.both(hold(0.38f, 0.5f, 1.18f, 1.32f, s), 0.46f - 0.28f * eat + 0.42f * back, 0.74f - 0.22f * eat + 0.14f * back) else g.right(hold(1.58f, 1.7f, 2.40f, 2.58f, s), 0.34f, 0.80f - 0.14f * pat)
                g.mouth = 1.0f * hold(0.92f, 1.00f, 1.10f, 1.16f, s); g.smile = if (s < 1.5f) 0.35f else 1f; g.open = if (s in 1.13f..1.28f) 0f else 1f; g.wide = 0.5f * bump(1.3f, 1.8f, s); g.glow = 0.4f + 0.35f * hold(1.45f, 1.6f, 2.3f, 2.6f, s); g.blush = 0.6f + 0.35f * smooth(1.4f, 1.7f, s); g.lean = -0.10f * hold(1.6f, 1.8f, 2.3f, 2.5f, s)
            }
            // the day's leaf is held up beside it
            Act.Calendar -> { val tap = bump(0.92f, 1.06f, s) + bump(1.14f, 1.28f, s); val look = hold(0.1f, 0.4f, 1.34f, 1.46f, s) + hold(1.95f, 2.05f, 2.45f, 2.55f, s); g.lookX = 0.9f * look; g.lookY = -0.55f + 0.55f * smooth(0.25f, 0.7f, s); g.tall = 1f + 0.10f * bump(0f, 0.3f, s) - 0.10f * bump(0.6f, 0.8f, s) - 0.07f * tap; g.right(hold(0.30f, 0.50f, 2.6f, 2.9f, s), if (s < 0.84f || s > 1.5f) 1.14f else 1.04f + 0.30f * tap, if (s < 0.84f || s > 1.5f) 0.52f else 0.12f); g.finger = hold(0.78f, 0.88f, 1.34f, 1.5f, s) * 0.6f; g.lean = -0.14f * hold(0.4f, 0.7f, 0.85f, 0.95f, s) + 0.12f * hold(0.85f, 0.95f, 1.3f, 1.45f, s) - 0.16f * hold(1.45f, 1.7f, 2.5f, 2.9f, s); g.wide = 0.4f * hold(1.4f, 1.5f, 1.8f, 2.0f, s); g.mouth = 0.35f * hold(1.42f, 1.5f, 1.75f, 1.9f, s); g.smile = 0.9f; g.happy = if (s in 2.60f..2.9f) 1f else 0f }
            // it jumps up and down with both hands in the air: now, now!
            Act.Ring -> { val b = 0.5f + 0.5f * cos((s % 1.6f) / 1.6f * TAU); val hop = abs(sin(s * 5.5f)); g.lean = 0.55f * sin(s * 11f) * b; g.floor = ROOMY; g.y = -0.42f * hop * b; g.tall = 1f + 0.10f * hop - 0.08f * (1 - hop); g.wide = 0.8f; g.mouth = 0.55f + 0.4f * b; g.smile = 1f; g.both(1f, 0.95f, -0.62f + 0.22f * sin(s * 22f) * b); g.glow = 0.7f + 0.5f * b; g.hard = 2f }

            // the room's light is breathed in and kept; let out again, it fills the room
            Act.LightsOut -> { val i = smooth(0f, 0.85f, s); g.size = 1f + 0.24f * i * (1f - smooth(0.9f, 1.15f, s)); g.tall = 1f + 0.06f * i - 0.22f * bump(0.9f, 1.2f, s); g.glow = 0.35f + 0.8f * i - 1.13f * smooth(0.98f, 1.25f, s); g.dim = if (s > 0.95f) 1f else 0f; g.open = if (s in 0.15f..0.95f || s in 2.25f..2.55f) 0f else 1f; g.mouth = 0.6f * hold(0.04f, 0.16f, 0.82f, 0.92f, s); g.smile = if (s < 0.95f) 0f else 0.7f; g.lookX = if (s in 1.35f..1.8f) -0.8f else if (s in 1.8f..2.2f) 0.8f else 0f; g.lookY = if (s > 1f) 0.1f else -0.2f; g.both(hold(0.9f, 1.0f, 1.5f, 1.8f, s), 0.20f, 0.64f) }
            Act.LightsOn -> { g.dim = if (s < 0.33f) 1f else 0f; g.size = 1f - 0.16f * bump(0f, 0.35f, s) + 0.18f * bump(0.35f, 0.75f, s); g.glow = 0.3f + 1.1f * smooth(0.3f, 0.5f, s) - 0.7f * smooth(0.8f, 1.9f, s); g.open = if (s in 0.05f..0.34f) 0f else 1f; g.wide = 0.8f * bump(0.34f, 1.2f, s); g.stars = hold(0.4f, 0.6f, 1.3f, 1.6f, s); g.tall = 1f - 0.16f * bump(0.05f, 0.3f, s) + 0.18f * bump(0.33f, 0.6f, s); g.mouth = 0.8f * hold(0.34f, 0.46f, 1.0f, 1.3f, s); g.smile = 1f; g.both(hold(0.32f, 0.45f, 1.1f, 1.4f, s), 1.0f, -0.55f) }
            // it sings out; or a finger to its lips
            Act.Louder -> { val a1 = bump(0.12f, 0.34f, s); val a2 = bump(0.34f, 0.60f, s); val a3 = hold(0.64f, 0.78f, 1.30f, 1.5f, s); val k = hold(0.08f, 0.2f, 1.35f, 1.6f, s); g.size = 1f + 0.05f * a1 + 0.10f * a2 + 0.20f * a3; g.tall = 1f + 0.05f * a1 + 0.08f * a2 + (0.12f + 0.02f * sin(s * 34f)) * a3 - 0.10f * bump(1.42f, 1.7f, s); g.mouth = 0.45f * a1 + 0.75f * a2 + 1.15f * a3; g.smile = 0.7f; g.happy = if (s in 0.62f..1.34f) 1f else 0f; g.both(k, 0.72f + 0.30f * a3, 0.52f - 0.55f * a3); g.stir = 0.15f * a3; g.glow = 0.4f + 0.2f * a1 + 0.3f * a2 + 0.6f * a3; g.blush = 0.6f + 0.4f * a3 }
            Act.Quieter -> { val k = hold(0.1f, 0.26f, 1.30f, 1.6f, s); g.size = 1f - 0.08f * k; g.tall = 1f - 0.08f * k; g.mouth = 0.08f * k; g.smile = 1.1f - 0.5f * k; g.wide = 0.65f * k; g.right(hold(0.06f, 0.22f, 1.5f, 1.75f, s), if (s < 1.34f) 0.19f * (if (s in 0.5f..0.86f) -0.85f else if (s in 0.9f..1.28f) 0.85f else 0f) else 0.84f, if (s < 1.34f) 0.66f else 0.42f); g.finger = k; g.hush = if (s < 1.3f) k else 0f; g.lookX = if (s in 0.5f..0.86f) -0.85f else if (s in 0.9f..1.28f) 0.85f else 0f; g.lean = 0.12f * k; g.wink = hold(1.38f, 1.46f, 1.72f, 1.82f, s); g.glow = 0.35f - 0.12f * k }

            // it hugs itself, turns in the air, and lands among stars
            Act.Love -> { val j = bump(0.34f, 0.90f, s); g.both(1f - smooth(2.3f, 2.5f, s), if (s < 0.26f) 0.34f else if (s < 1.62f) 1.0f else 0.42f, if (s < 0.36f) 0.46f else if (s < 1.48f) -0.62f else 0.44f); g.floor = ROOMY; g.y = -0.95f * j - 0.16f * bump(1.12f, 1.36f, s); g.tall = 1f - 0.26f * bump(0.10f, 0.36f, s) + 0.12f * j - 0.20f * bump(0.90f, 1.10f, s); g.turn = TAU * smooth(0.36f, 0.90f, s); g.happy = if (s in 1.35f..2.6f || s < 0.34f) 1f else 0f; g.stars = hold(0.5f, 0.8f, 1.2f, 1.35f, s); g.mouth = 0.85f * hold(0.34f, 0.5f, 1.5f, 1.8f, s); g.smile = 1f; g.blush = 1f; g.glow = 0.5f + 0.7f * bump(0.2f, 1.6f, s) }
            Act.Like -> { g.y = -0.34f * bump(0.12f, 0.46f, s) - 0.14f * bump(0.62f, 0.84f, s); g.tall = 1f - 0.18f * bump(0f, 0.16f, s) + 0.08f * bump(0.14f, 0.4f, s) - 0.12f * bump(0.46f, 0.62f, s); g.happy = if (s in 0.30f..0.60f) 1f else 0f; g.stars = hold(0.68f, 0.82f, 1.15f, 1.35f, s); g.smile = 1f; g.mouth = 0.5f * hold(0.14f, 0.24f, 1.15f, 1.35f, s); g.blush = 0.8f; g.both(hold(0.1f, 0.2f, 1.25f, 1.5f, s), 0.26f + 0.16f * abs(cos(s * 12f)), 0.58f); g.lean = 0.14f * sin(s * 6f) * hold(0.5f, 0.7f, 1.2f, 1.5f, s); g.glow = 0.4f + 0.4f * bump(0.1f, 1f, s) }
            // it tastes it, makes a face, and flicks it away
            Act.NoLove -> {
                // (a taste; bleh; a slap, and it is off; well, well)
                val bleh = hold(0.52f, 0.62f, 0.92f, 1.02f, s); val shrug = hold(1.44f, 1.56f, 1.84f, 2.0f, s); val hit = hold(0.96f, 1.08f, 1.16f, 1.30f, s)
                g.lookX = if (s < 0.5f) -0.9f else if (s in 1.02f..1.42f) -0.8f else 0f; g.lean = 0.20f * sin(s * 30f) * bleh * 0.5f + 0.16f * bump(0.84f, 1.02f, s) - 0.40f * hit; g.open = if (bleh > 0.4f) 0f else 1f; g.tongue = if (s in 0.20f..0.44f) 0.7f else 1.7f * bleh
                g.smile = if (s < 1.40f) -0.7f else 0.9f; g.blush = 0.35f; g.glow = 0.28f + 0.1f * shrug
                if (shrug > 0.01f && s > 1.4f) { g.both(shrug, 1.0f, 0.12f - 0.14f * shrug); g.tall = 1f - 0.10f * shrug; g.odd = 0.4f * shrug; g.aside = 0.8f * shrug } else { g.left(hold(0.62f, 0.78f, 1.28f, 1.42f, s), -0.62f - 0.66f * smooth(0.98f, 1.08f, s), 0.66f - 0.56f * smooth(0.94f, 1.08f, s)); g.tall = 1f - 0.08f * bleh }
            }
            // its head on one side, a hand at its cheek, one eye larger: say that again?
            Act.Lost -> { val k = hold(0f, 0.25f, 2.0f, 2.3f, s); val side = 1f - 2f * smooth(1.04f, 1.22f, s); g.lean = -0.50f * k * side; g.odd = 0.9f * k * side; g.lookX = -0.35f * k * side; g.lookY = -0.10f * k - 0.3f * bump(1.0f, 1.3f, s); g.smile = -0.35f * k; g.mouth = 0.14f * k + 0.12f * hold(1.2f, 1.28f, 1.5f, 1.6f, s); g.tall = 1f - 0.08f * bump(1.0f, 1.26f, s); if (s < 1.12f) g.left(k, -0.66f, 0.62f) else g.right(k, 0.66f, 0.62f); g.blush = 0.6f }
            // it winds itself back
            Act.Undo -> { g.turn = -TAU * smooth(0.10f, 0.66f, s); g.tall = 1f - 0.18f * bump(0f, 0.18f, s) - 0.14f * bump(0.66f, 0.9f, s); g.y = -0.30f * bump(0.12f, 0.62f, s); g.both(hold(0.05f, 0.2f, 1.1f, 1.3f, s), 1.0f, 0.1f); val dizzy = hold(0.66f, 0.74f, 1.06f, 1.2f, s); g.lean = 0.26f * sin((s - 0.66f) * 11f) * dizzy; g.lookX = 0.8f * sin((s - 0.66f) * 15f) * dizzy; g.lookY = 0.5f * cos((s - 0.66f) * 15f) * dizzy; g.mouth = 0.22f * dizzy; g.smile = if (dizzy > 0.5f) 0.1f else 1f; g.wide = 0.5f * dizzy }

            // the sun comes up beside it, and it puts on its sunglasses
            Act.Sun -> { val k = if (s < 3.4f) 0f else (s - 3.4f) % 5.4f; val over = if (s < 3.4f) 0f else hold(0.3f, 0.5f, 1.5f, 1.7f, k); g.lookY = -0.55f + 0.5f * smooth(0.6f, 0.9f, s) + 0.1f * over; g.lookX = 0.5f * (1f - smooth(0.6f, 0.9f, s)); g.open = if (s in 0.45f..0.8f) 0.5f else 1f; g.glow = 0.35f + 0.6f * smooth(0.2f, 1f, s); g.smile = 1f; g.wink = hold(0.75f, 0.85f, 1.2f, 1.3f, if (s < 3.4f) 0f else k); g.both(hold(0.8f, 0.95f, 1.45f, 1.7f, s), 0.72f, 0.02f); if (over > 0.01f) g.right(over, 0.80f, 0.26f); g.drop = over; g.lean = 0.16f * smooth(1.4f, 1.7f, s) + 0.08f * sin(s * 2.2f) * smooth(1.6f, 2f, s); g.tall = 1f - 0.08f * bump(1.2f, 1.45f, s) }
            // under a very small umbrella
            Act.Rain -> { val up = smooth(0.15f, 0.45f, s); g.floor = ROOMY + 0.05f; g.lookY = -0.7f * (1f - smooth(1.0f, 1.3f, s)) + 0.05f; g.lookX = 0.25f * sin(s * 1.4f); g.right(up, 0.88f, 0.18f + 0.03f * sin(s * 3f)); val feel = if (s < 4.2f) 0f else hold(0.6f, 0.85f, 2.0f, 2.2f, s % 8.4f - 4.2f); if (feel > 0f) { g.left(feel, -1.22f, 0.02f + 0.06f * bump(1.3f, 1.6f, s % 8.4f - 4.2f)); g.lookX = -0.8f * feel; g.wide = 0.5f * feel }; g.lean = -0.10f + 0.06f * sin(s * 1.5f); g.smile = 0.6f; g.happy = if (s % 4.2f > 2.9f) 1f else 0f }
            // it catches the flakes with its mouth, until there is a cap of snow to shake off
            Act.Snow -> { val k = s % SNOW; val shake = bump(SNOW - 0.75f, SNOW, k); g.floor = ROOMY; g.lookY = -0.75f; g.lookX = 0.35f * sin(k * 1.7f) * (1f - shake); g.mouth = (0.55f + 0.2f * sin(k * 3f)) * hold(0.5f, 0.8f, 3.2f, 3.6f, k); g.smile = 0.9f; g.lean = 0.8f * sin(k * 34f) * shake; g.open = if (shake > 0.15f) 0f else 1f; g.both(hold(0.4f, 0.7f, 3.4f, 3.8f, k), 0.92f, 0.10f); g.size = 0.97f; g.blush = 0.95f; g.hard = 1f + shake }
            Act.Cloud -> {
                // (it comes down on its head, and is hair; blown off again, and that was fun)
                val k = s % CLOUD; val on = hold(1.35f, 1.6f, 2.68f, 2.78f, k); val blow = hold(2.46f, 2.60f, 2.95f, 3.05f, k); val fun1 = hold(3.20f, 3.35f, 4.1f, 4.3f, k)
                g.floor = ROOMY + 0.05f; g.hat = on; g.lookY = if (k < 3.1f) -0.8f + 0.5f * hold(1.9f, 2.0f, 2.3f, 2.4f, k) else if (fun1 > 0.1f) 0f else -0.5f; g.lookX = if (k < 1.5f) -0.8f + 0.8f * smooth(0f, 1.4f, k) else if (k < 3.1f) 0f else if (fun1 > 0.1f) 0f else 0.7f
                g.tall = 1f - 0.12f * bump(1.45f, 1.75f, k) + 0.10f * bump(2.2f, 2.56f, k) - 0.08f * blow; g.wide = 0.7f * hold(1.5f, 1.6f, 2.0f, 2.3f, k); g.smile = if (k in 1.5f..2.4f) 0.2f else 0.9f; g.mouth = 0.20f * hold(2.2f, 2.3f, 2.42f, 2.46f, k) + 0.34f * blow + (0.55f + 0.25f * sin(k * 21f)) * fun1; g.blush = 0.6f + 0.5f * blow; if (blow > 0.3f) g.smile = -0.1f
                g.happy = if (fun1 > 0.4f) 1f else 0f; g.y = -0.08f * abs(sin(k * 10.5f)) * fun1; g.both(fun1, 0.46f, 0.52f)
            }
            // leaning into it, hands out, what it has on its head flat back
            Act.Wind -> { val k = s % 5.2f; val big = hold(2.6f, 3.0f, 3.9f, 4.3f, k); val gust = (0.72f + 0.12f * sin(s * 2.7f) * sin(s * 1.1f) + 0.34f * big) * smooth(0f, 0.35f, s); g.x = 0.10f * gust - 0.34f * big; g.lean = -0.40f * gust; g.open = if (big > 0.6f) 0f else 1f; g.wide = 0.3f * (1f - big); g.lookX = 0.4f * (1f - big); g.smile = if (big > 0.5f) -0.6f else if (k > 4.3f) 1f else 0.1f; g.mouth = if (k in 4.35f..4.9f) 0.45f else 0f; g.stir = 0.14f * gust; g.wind = gust; g.both(smooth(0.1f, 0.4f, s), 0.94f, 0.10f); g.ly = -0.05f - 0.25f * big; g.ry = 0.35f - 0.35f * big }
            // it counts the clouds, there is a flash, and it is very small for a while
            Act.Storm -> { val k = s % STORM; val scare = hold(1.34f, 1.40f, 2.75f, 3.2f, k); g.floor = ROOMY + 0.10f; g.y = -0.20f * bump(1.30f, 1.48f, k); g.lookY = -0.75f * (1f - scare); g.tall = 1f - 0.26f * hold(1.44f, 1.52f, 2.75f, 3.2f, k); g.size = 1f - 0.08f * scare; g.open = if (k in 1.50f..2.55f) 0f else 1f; g.peek = hold(2.0f, 2.1f, 2.6f, 2.7f, k); g.wide = 0.9f * bump(1.30f, 1.54f, k) + 0.5f * hold(2.5f, 2.6f, 3.0f, 3.4f, k); g.x = 0.030f * sin(s * 60f) * scare; g.both(scare, 0.50f, -0.40f); g.down = scare; g.smile = 0.4f - 1.0f * scare; g.mouth = 0.5f * hold(1.34f, 1.40f, 1.56f, 1.7f, k); g.lookX = if (k in 2.1f..2.32f) -0.9f else if (k in 2.34f..2.56f) 0.9f else 0f; g.hard = 1f + scare }
            // it melts a little, and fans itself
            Act.Hot -> { val m = smooth(0.1f, 1.0f, s); val k = s % 4f; val sigh = if (s < 2f) 0f else hold(2.6f, 2.8f, 3.3f, 3.6f, k); val sw = sin(s * 4.4f); g.tall = 1f - 0.16f * m + 0.10f * bump(2.3f, 2.8f, if (s < 2f) 0f else k) - 0.08f * sigh; g.size = 1f + 0.05f * m; g.open = if (sigh > 0.4f) 0f else 1f; g.sleepy = 0.45f * m; g.mouth = 0.20f * m * (1f - sigh) + 0.55f * sigh; g.smile = if (sigh > 0.3f) -0.2f else 0.2f; g.blush = 0.55f + 0.65f * m; g.lookX = 0.35f * hold(0.6f, 0.9f, 2.2f, 2.5f, k); g.right(smooth(0.5f, 0.7f, s), 1.50f - 0.10f * sw, 0.34f); g.lean = 0.08f - 0.06f * sw; g.fan = smooth(0.5f, 0.7f, s); g.wind = 0.10f * max(0f, sw) * g.fan; g.down = 0.35f * sigh }
            // a scarf, and chattering teeth
            Act.Cold -> { g.x = 0.028f * sin(s * 52f) * (1f - hold(1.9f, 2.1f, 3.0f, 3.3f, s % 4f)); g.tall = 0.94f; g.size = 0.96f; g.both(smooth(0.3f, 0.5f, s), 0.30f + 0.03f * sin(s * 26f), 0.66f); g.smile = -0.1f; g.mouth = 0.10f + 0.05f * sin(s * 52f); g.blush = 1f; g.happy = if (s % 4f in 2.0f..2.9f) 1f else 0f; val stamp = hold(3.0f, 3.1f, 3.8f, 3.9f, s % 4f); g.y = -0.10f * abs(sin(s * 15f)) * stamp; g.lean = 0.14f * sin(s * 7.5f) * stamp; g.hard = 1.6f }
            // a yawn, a nightcap, and a bubble that comes and goes with its breath
            Act.Night -> { g.hat = smooth(0.95f, 1.1f, s); g.open = if (s < 0.25f) 0.8f else if (s < 0.95f) 0f else if (s < 1.7f) 1f else 0f; g.sleepy = if (s in 0.9f..1.8f) 0.55f else 0f; g.mouth = 0.95f * hold(0.25f, 0.45f, 0.75f, 0.95f, s); g.smile = 0.5f; g.right(hold(0.3f, 0.42f, 0.85f, 1.0f, s), 0.26f, 0.44f); val br = sin((s - 1.7f) * 1.9f); g.tall = 1f + 0.18f * bump(0.2f, 0.95f, s) - 0.05f * smooth(1.6f, 2f, s) + 0.05f * br * smooth(1.8f, 2.4f, s); g.glow = 0.4f - 0.25f * smooth(1f, 2.6f, s); g.lean = 0.24f * smooth(1.6f, 2.3f, s); g.blush = 0.8f }
            // it stretches as far as it goes, and there is the day
            Act.Morning -> { val st = hold(0.3f, 0.75f, 1.25f, 1.45f, s); g.open = if (s < 1.35f) 0f else 1f; g.sleepy = 0.3f * (1f - smooth(1.4f, 1.9f, s)); g.tall = 1f - 0.14f * bump(0f, 0.3f, s) + 0.34f * st - 0.16f * bump(1.38f, 1.62f, s); g.both(hold(0.2f, 0.45f, 2.7f, 3.0f, s), if (s < 1.4f) 0.62f else 0.95f, if (s < 1.4f) -1.02f else 0.0f - 0.25f * abs(sin((s - 1.4f) * 7f))); g.mouth = 0.85f * hold(0.35f, 0.6f, 1.15f, 1.3f, s) + 0.5f * hold(1.5f, 1.65f, 2.2f, 2.5f, s); g.smile = if (s < 1.35f) 0.2f else 1f; g.happy = if (s > 2.0f && s < 3.2f) 1f else 0f; g.wide = 0.5f * bump(1.4f, 2.0f, s); g.glow = 0.35f + 0.55f * smooth(1.1f, 1.8f, s) }

            // thrown, watched, and caught on its head
            Act.Coin -> { g.floor = ROOMY; g.tall = 1f - 0.24f * bump(0f, 0.2f, s) + 0.16f * bump(0.18f, 0.4f, s) - 0.20f * bump(1.04f, 1.26f, s); g.right(hold(0.02f, 0.1f, 0.4f, 0.6f, s), if (s < 0.16f) 1.0f else 0.72f, if (s < 0.16f) 0.42f else -0.95f); g.lookY = -1f * hold(0.12f, 0.2f, 1.0f, 1.2f, s); g.mouth = 0.45f * hold(0.25f, 0.4f, 1.05f, 1.2f, s) + 0.5f * hold(1.36f, 1.46f, 1.9f, 2.1f, s); g.wide = 0.6f * bump(0.2f, 1.1f, s) + 0.5f * hold(1.1f, 1.2f, 1.3f, 1.4f, s); g.both(hold(1.34f, 1.46f, 2.2f, 2.45f, s).coerceAtLeast(if (s < 1.2f) 0f else 0f).let { if (s < 1.2f) g.handR else it }, if (s < 1.2f) g.rx else 1.0f, if (s < 1.2f) g.ry else -0.12f); if (s < 1.2f) g.handL = 0f; g.lookX = 0.14f * sin(s * 9f) * hold(1.3f, 1.4f, 2.0f, 2.2f, s); g.lean = 0.10f * sin(s * 9f) * hold(1.3f, 1.4f, 2.0f, 2.2f, s); g.smile = 1f; g.hat = hold(0.80f, 0.98f, 2.25f, 2.45f, s) }
            // it is the die itself
            Act.Dice -> { g.boxy = hold(0f, 0.2f, 1.95f, 2.15f, s); g.turn = TAU * smooth(0.1f, 0.75f, s); g.y = -0.60f * bump(0.1f, 0.55f, s) - 0.16f * bump(0.55f, 0.8f, s); g.tall = 1f - 0.22f * bump(0.72f, 0.94f, s) + 0.06f * bump(0.92f, 1.1f, s) + 0.10f * bump(1.95f, 2.2f, s); g.hat = g.boxy; g.wide = 0.5f * hold(2.0f, 2.1f, 2.3f, 2.5f, s); g.mouth = 0.5f * hold(2.05f, 2.15f, 2.4f, 2.55f, s); g.smile = 1f }
            // it waves
            Act.Hello -> { g.y = -0.26f * bump(0.10f, 0.42f, s); g.tall = 1f - 0.16f * bump(0f, 0.16f, s) + 0.08f * bump(0.12f, 0.4f, s) - 0.10f * bump(0.42f, 0.6f, s); val k = hold(0.12f, 0.26f, 1.75f, 2.0f, s); g.right(k, 1.02f + 0.12f * sin(s * 14f), -0.42f); g.lean = 0.16f * k + 0.05f * sin(s * 7f) * k; g.mouth = 0.65f * hold(0.16f, 0.28f, 0.7f, 0.9f, s); g.smile = 1f; g.happy = if (s in 0.9f..1.5f) 1f else 0f; g.blush = 0.75f; g.glow = 0.4f + 0.5f * bump(0.2f, 1f, s) }
            // that's me: as tall as it goes, a hand on its chest, and a bow
            Act.Me -> { val proud = hold(0.05f, 0.25f, 0.98f, 1.12f, s); val bow = hold(1.14f, 1.32f, 1.60f, 1.85f, s); g.tall = 1f + 0.16f * proud - 0.14f * bow; g.lookY = -0.35f * proud; g.open = if (s in 0.30f..0.62f) 0f else 1f; g.smile = 1.1f; g.bow = 0.75f * bow; g.down = 0.8f * bow; g.right(hold(0.10f, 0.25f, 1.9f, 2.1f, s), if (bow > 0.3f) 0.40f else 0.26f, 0.70f - 0.01f * bow - 0.05f * abs(sin(s * 9f)) * proud); g.left(hold(1.08f, 1.2f, 1.75f, 2.0f, s), -1.08f, 0.05f - 0.25f * bow); g.mouth = 0.5f * hold(0.66f, 0.74f, 0.9f, 1.05f, s); g.blush = 0.8f; g.glow = 0.4f + 0.6f * proud; g.wink = hold(1.84f, 1.92f, 2.10f, 2.2f, s) }
            Act.Bye -> { val off = smooth(0.2f, 1.3f, s); val u = ((s - 0.12f) / 1.30f).coerceIn(0f, 1f); val w = TAU * 3f * (1f - (1f - u).pow(1.7f)); val last = hold(1.66f, 1.76f, 2.0f, 2.12f, s); val rest = hold(1.36f, 1.48f, 1.62f, 1.72f, s); g.right(hold(0.05f, 0.16f, 2.05f, 2.2f, s), 1.04f + 0.17f * sin(w) + 0.15f * sin((s - 1.7f) * 20f) * last, -0.40f + 0.72f * rest + 0.24f * last); g.size = 1f - 0.12f * off; g.x = -0.16f * off; g.y = -0.07f * abs(sin(s * 7f)) * (1f - smooth(1.1f, 1.3f, s)); g.lean = 0.16f * (1f - off) - 0.10f * off; g.smile = 0.8f; g.sleepy = 0.22f * smooth(0.9f, 1.4f, s); g.mouth = 0.4f * hold(0.14f, 0.24f, 0.7f, 0.9f, s); g.happy = if (last > 0.5f) 1f else 0f; g.blush = 0.8f; g.glow = 0.38f - 0.12f * off }
            // a deep bow
            Act.Thanks -> { val k = hold(0.16f, 0.42f, 0.82f, 1.02f, s); g.tall = 1f - 0.16f * k + 0.10f * bump(0.95f, 1.25f, s); g.bow = 0.6f * k; g.lookY = 0.3f * k; g.down = k; g.open = if (s in 0.22f..0.95f) 0f else 1f; g.both(hold(0.05f, 0.2f, 1.9f, 2.2f, s), 0.17f + 0.17f * k, 0.72f - 0.12f * k); g.happy = if (s in 1.12f..1.5f) 1f else 0f; g.blush = 1.1f; g.smile = 1f; g.glow = 0.35f + 0.5f * smooth(0.9f, 1.3f, s); g.lean = 0.10f * hold(1.1f, 1.3f, 1.8f, 2.1f, s) }
            // oh, stop it
            Act.Shy -> { val k = hold(0.1f, 0.35f, 2.2f, 2.6f, s); g.lean = (-0.28f + 0.16f * sin(s * 5f)) * k; g.both(k, 0.70f, 0.52f); g.blush = 0.5f + 0.7f * k; g.happy = if (s in 0.2f..1.3f) 1f else 0f; g.lookX = -0.6f * k; g.lookY = 0.35f * k; g.smile = 0.9f; g.tall = 1f - 0.07f * k }
            Act.Laugh -> { val k = hold(0.05f, 0.2f, 1.9f, 2.3f, s); val ha = abs(sin(s * 10.5f)); g.y = -0.14f * ha * k; g.tall = 1f + (0.08f * ha - 0.06f) * k; g.mouth = (0.65f + 0.35f * ha) * k; g.smile = 1.1f; g.happy = k; g.both(k, 0.46f, 0.50f); g.lean = 0.16f * sin(s * 2.6f) * k; g.blush = 0.95f }

            // popcorn, one after the other, with its eyes on the picture
            Act.Film -> {
                // (one tossed up and caught; the next one lands on its head first)
                val c1 = s in 1.16f..1.75f; val c2 = s in 2.62f..3.05f; val chew = if (c1 || c2) 0.16f * abs(sin(s * 17f)) else 0f; val t1 = bump(0.52f, 0.72f, s); val t2 = bump(1.78f, 1.98f, s)
                g.left(hold(0.10f, 0.3f, 3.0f, 3.25f, s), -0.60f, 0.80f); g.right(hold(0.28f, 0.42f, 2.5f, 2.8f, s), if (s in 0.56f..1.25f || s in 1.82f..2.6f) 1.02f else if (s in 1.25f..1.7f) 0.16f else 0.70f, if (s in 0.60f..1.25f || s in 1.86f..2.6f) 0.10f else 0.78f); g.ry -= 0.25f * (t1 + t2)
                g.mouth = chew + 0.95f * hold(0.80f, 0.95f, 1.10f, 1.18f, s) + 0.95f * hold(2.02f, 2.12f, 2.26f, 2.34f, s) + 0.7f * hold(2.44f, 2.50f, 2.58f, 2.64f, s); g.lookY = -0.95f * hold(0.62f, 0.72f, 1.06f, 1.18f, s) - 1f * hold(1.90f, 2.0f, 2.52f, 2.62f, s); g.lookX = if (s < 0.6f) -0.3f else if (c1) 0.7f else 0.10f; g.wide = 0.4f * hold(0.6f, 0.7f, 1.1f, 1.2f, s) + 0.9f * hold(2.28f, 2.34f, 2.5f, 2.6f, s)
                g.smile = 0.9f; g.happy = if (s in 2.70f..3.05f) 1f else 0f; g.tall = 1f - 0.10f * bump(0.10f, 0.35f, s) + 0.10f * hold(0.85f, 1.0f, 1.10f, 1.16f, s) - 0.14f * bump(1.14f, 1.34f, s) - 0.12f * bump(2.26f, 2.44f, s); g.blush = 0.8f
            }
            // it leans into every turn, its tongue out
            Act.Game -> { val k = hold(0.15f, 0.35f, 2.96f, 3.1f, s); val w = sin(s * 5.2f); val won = hold(2.15f, 2.27f, 2.84f, 3.02f, s); g.both(k, 0.44f, 0.84f + 0.36f * hold(2.00f, 2.10f, 2.14f, 2.18f, s)); g.ly += 0.06f * w * k; g.ry -= 0.06f * w * k; if (won > 0.05f) { g.ly -= 2.05f * won; g.ry -= 2.05f * won }; g.lean = 0.34f * w * k * (1f - 0.8f * won); g.lookX = 0.35f * w * (1f - won); g.lookY = 0.45f * (1f - won); g.tongue = if (s in 0.5f..2.1f) 1f else 0f; g.aside = 0.9f * hold(0.4f, 0.5f, 2.0f, 2.15f, s); g.smile = 0.8f; g.y = -0.30f * bump(2.2f, 2.5f, s) - 0.16f * bump(2.5f, 2.74f, s); g.stars = won; g.mouth = 0.8f * won }
            // it knocks on a small screen until somebody is home
            Act.Pc -> { g.lookX = 0.9f * hold(0.1f, 0.3f, 1.9f, 2.2f, s); g.lookY = 0.05f; val kn = if (s in 0.55f..1.25f) abs(sin((s - 0.55f) / 0.7f * 3 * PI.toFloat())) else 0f; g.right(hold(0.3f, 0.48f, 1.3f, 1.5f, s), 0.92f + 0.20f * kn, 0.05f); g.lean = 0.10f + 0.10f * kn; g.wide = 0.7f * hold(1.3f, 1.42f, 1.8f, 2.2f, s); g.mouth = 0.4f * hold(1.32f, 1.42f, 1.7f, 1.9f, s); g.smile = 0.9f; g.happy = if (s in 1.9f..2.8f) 1f else 0f; g.y = -0.14f * bump(1.32f, 1.6f, s) }
            // through a glass far too large for it
            Act.Search -> { val u = 0.5f - 0.5f * cos((s - 0.35f).coerceAtLeast(0f) * 2.5f); g.right(hold(0.1f, 0.3f, 2.8f, 3.1f, s), 0.98f, 0.55f); g.x = -0.16f + 0.32f * u; g.lean = -0.20f + 0.40f * u; g.lookX = -0.5f + 1.0f * u; g.lookY = 0.10f; g.smile = 0.2f; g.odd = 0f; g.aside = -1.8f * hold(0.1f, 0.3f, 2.9f, 3.1f, s); g.glass = hold(0.1f, 0.3f, 2.8f, 3.1f, s) }
            // it looks at the watch on its wrist, and then at you
            Act.Clock -> { val k = hold(0.1f, 0.3f, 2.1f, 2.4f, s); val own = hold(0.15f, 0.3f, 0.92f, 1.05f, s); val tap = bump(0.48f, 0.62f, s) + bump(0.68f, 0.82f, s); g.left(k, -0.96f - 0.04f * tap - 0.06f * bump(1.0f, 1.3f, s), 0.30f - 0.10f * smooth(0.95f, 1.1f, s)); g.lookX = -0.9f * own; g.lookY = 0.3f * own; g.lean = -0.18f * own + 0.10f * smooth(1.0f, 1.2f, s) * k; g.odd = -0.35f * hold(0.3f, 0.4f, 0.85f, 0.95f, s); g.right(hold(0.28f, 0.44f, 0.84f, 0.95f, s), -0.62f - 0.34f * tap, 0.72f - 0.16f * tap); g.finger = 0f; g.mouth = 0.45f * bump(1.02f, 1.6f, s); g.smile = if (s < 1.0f) 0.35f else 1f; g.tall = 1f - 0.05f * tap + 0.08f * bump(1.0f, 1.3f, s); g.wink = hold(1.75f, 1.83f, 2.15f, 2.25f, s) }
            // reading glasses, and a line at a time
            Act.Read -> { val k = hold(0.1f, 0.35f, 2.4f, 2.7f, s); g.both(k, 0.46f, 0.58f); g.lookY = 0.55f * k; g.lookX = (-0.6f + 1.2f * Buddy.frac((s - 0.5f).coerceAtLeast(0f) * 1.35f)) * k; g.mouth = 0.10f * k * abs(sin(s * 15f)); g.smile = 0.4f; g.happy = if (s > 2.3f) 1f else 0f; g.lean = 0.04f }
            // stop: both hands up, not breathing
            Act.Pause -> { val k = hold(0.02f, 0.14f, 1.3f, 1.5f, s); g.right(k, if (s < 0.14f) 0.72f else 1.12f, if (s < 0.14f) -0.45f else 0.10f); g.left(hold(0.12f, 0.2f, 1.3f, 1.5f, s), -0.98f, 0.02f); g.tall = 1f - 0.10f * bump(0f, 0.14f, s) + 0.06f * hold(0.14f, 0.2f, 1.3f, 1.4f, s) - 0.10f * bump(1.32f, 1.56f, s); g.lean = 0.16f * hold(0.08f, 0.18f, 1.3f, 1.45f, s); g.wide = 0.8f * hold(0.12f, 0.2f, 1.28f, 1.4f, s); g.smile = if (s > 1.35f) 0.8f else 0.1f; g.mouth = 0.10f * hold(0.14f, 0.2f, 1.28f, 1.34f, s); g.frozen = s in 0.2f..1.3f; g.hard = 1.8f }
            // and off it goes
            Act.Play -> { g.x = -0.18f * bump(0f, 0.24f, s) + 0.34f * bump(0.22f, 0.7f, s); g.lean = -0.25f * bump(0f, 0.24f, s) + 0.45f * bump(0.22f, 0.7f, s); g.tall = 1f - 0.14f * bump(0f, 0.22f, s); g.right(hold(0.10f, 0.22f, 1.1f, 1.4f, s), if (s < 0.2f) 0.55f else if (s < 0.43f) 0.94f else 1.10f, if (s < 0.2f) 0.30f else -0.05f); g.lookX = if (s in 0.22f..1.05f) 0.85f else 0f; g.mouth = 0.7f * hold(0.2f, 0.3f, 0.8f, 1.0f, s); g.smile = 1f; g.y = -0.16f * bump(1.04f, 1.28f, s); g.left(hold(1.0f, 1.12f, 1.4f, 1.6f, s), -0.95f, -0.35f); g.wide = 0.4f * hold(0.2f, 0.3f, 1.2f, 1.4f, s) }
            Act.Skip -> { val run = hold(0.15f, 0.3f, 0.95f, 1.12f, s); g.lean = -0.2f * bump(0f, 0.18f, s) + 0.55f * run - 0.35f * bump(1.0f, 1.3f, s); g.x = 0.24f * run; g.y = -0.11f * abs(sin(s * 20f)) * run; g.lookX = 0.9f * run; g.both(run, 0.85f, 0.35f); g.lx += 0.22f * sin(s * 20f) * run; g.rx += (0.10f + 0.13f * sin(s * 20f)) * run; g.smile = 0.8f; g.mouth = 0.3f * run + 0.35f * hold(1.08f, 1.16f, 1.34f, 1.45f, s); g.tall = 1f - 0.14f * bump(0f, 0.18f, s) - 0.12f * bump(1.02f, 1.26f, s); g.blush = 0.6f + 0.4f * smooth(0.5f, 1f, s) }
            Act.Back -> { val run = hold(0.12f, 0.26f, 1.02f, 1.2f, s); val st = Buddy.frac(s * 3.3f); g.lean = 0.34f * run - 0.3f * bump(1.02f, 1.3f, s); g.x = -0.40f * smooth(0.2f, 1.0f, s) * (1f - smooth(1.12f, 1.45f, s)) - 0.05f * sin(st * TAU) * run; g.lookX = if (s < 0.9f) 0.55f * run else -0.8f * run; g.both(run, 0.80f, 0.36f); g.rx += 0.10f * run; g.ly -= 0.26f * max(0f, sin(s * 20.7f)) * run; g.ry -= 0.26f * max(0f, -sin(s * 20.7f)) * run; g.tall = 1f + 0.05f * sin(s * 20.7f) * run; g.sleepy = 0.30f * run * (1f - smooth(0.8f, 0.95f, s)); g.smile = 0.9f; g.aside = 0.7f * run; g.spin = TAU * smooth(1.02f, 1.48f, s) }
            // it goes in a book with everything else worth keeping
            Act.Save -> { val hug = hold(1.34f, 1.5f, 2.2f, 2.4f, s); g.both(hold(0.1f, 0.3f, 2.2f, 2.5f, s), 0.46f - 0.08f * hug, 0.80f - 0.02f * hug); g.lookY = 0.75f * hold(0.1f, 0.3f, 1.2f, 1.34f, s); g.tall = 1f - 0.14f * bump(1.05f, 1.28f, s) - 0.08f * hug; g.open = if (hug > 0.5f) 0f else 1f; g.smile = 1f; g.lean = 0.16f * sin((s - 1.4f) * 4.6f) * hug; g.blush = 0.7f + 0.4f * hug; g.glow = 0.4f + 0.3f * hug }
            // there!
            Act.Done -> { g.y = -0.44f * bump(0.16f, 0.54f, s); g.tall = 1f - 0.20f * bump(0f, 0.2f, s) + 0.10f * bump(0.16f, 0.5f, s) - 0.16f * bump(0.54f, 0.74f, s); g.both(hold(0.14f, 0.26f, 1.5f, 1.8f, s), 0.95f, if (s < 1.0f) -0.70f else 0.20f); g.mouth = 0.8f * hold(0.16f, 0.28f, 0.9f, 1.1f, s); g.smile = 1f; g.happy = if (s in 0.3f..1.0f) 1f else 0f; val look = hold(1.02f, 1.12f, 1.42f, 1.52f, s); g.lookX = 0.8f * look; g.lookY = -0.75f * look + 0.5f * bump(1.50f, 1.74f, s); g.tall -= 0.07f * bump(1.50f, 1.76f, s); g.blush = 0.8f }
            // it could not, and it is sorry
            Act.Sorry -> { val k = hold(0.1f, 0.4f, 2.1f, 2.5f, s); g.tall = 1f - 0.08f * k; g.lean = 0.14f * sin(s * 2.2f) * k; g.lookY = 0.10f * k; g.lookX = 0.35f * sin(s * 2.2f) * k; g.smile = 0.6f - 1.4f * k; g.wide = 0.35f * k; g.both(k, 0.17f + 0.05f * abs(sin(s * 6f)), 0.68f); g.glow = 0.24f; g.blush = 0.65f; g.down = k }
            // a paper hat and everything in the air
            Act.Party -> { val j = abs(sin(s * 5.4f)); g.hat = smooth(0.1f, 0.22f, s) * (1f - smooth(3.3f, 3.5f, s)); g.floor = ROOMY * 0.8f; g.y = -0.30f * j * (1f - smooth(2.6f, 3.0f, s)); g.tall = 1f + 0.08f * j - 0.06f; g.both(hold(0.15f, 0.3f, 2.9f, 3.2f, s), 0.95f, -0.55f + 0.18f * sin(s * 10.8f)); g.mouth = 0.8f * hold(0.2f, 0.3f, 2.4f, 2.8f, s); g.smile = 1f; g.happy = if (s in 0.5f..1.5f || s > 2.4f) 1f else 0f; g.stars = hold(1.5f, 1.65f, 2.3f, 2.4f, s); g.blush = 1f; g.glow = 0.7f; g.hard = 1.4f }
            // side to side on the beat, a turn on the eighth
            Act.Dance -> { val n = s / BEAT; val b = Buddy.frac(n); val side = if (n.toInt() % 2 == 0) 1f else -1f; val down = (1f - b).pow(2); g.tall = 1f - 0.16f * down + 0.06f * (1f - down); g.lean = 0.34f * side * smooth(0f, 0.5f, b); g.x = 0.20f * side * smooth(0f, 0.6f, b) - 0.20f * side * (1f - smooth(0f, 0.6f, b)) * (if (s > BEAT) 1f else 0f); g.y = -0.16f * bump(0.1f, 0.9f, b); g.left(1f, -0.88f, if (side < 0) -0.45f else 0.25f); g.right(1f, 0.88f, if (side > 0) -0.45f else 0.25f); val bar = n % 8f; if (bar > 6.9f) g.spin = TAU * smooth(6.95f, 7.95f, bar); g.happy = if (n.toInt() % 4 < 3) 1f else 0f; g.smile = 1f; g.mouth = 0.4f * (if (n.toInt() % 4 == 3) 1f else 0f); g.blush = 0.8f; g.hard = 1.5f }
            Act.Yawn -> { val u = smooth(0.20f, 1.0f, s) * (1f - smooth(1.16f, 1.34f, s)); val shake = hold(0.96f, 1.0f, 1.14f, 1.2f, s); g.open = if (s in 0.42f..1.42f) 0f else 0.9f; g.mouth = 2.0f * u * u + 0.06f * sin(s * 70f) * shake; g.smile = 0.2f; g.tall = 1f - 0.06f * bump(0f, 0.3f, s) + 0.24f * u + 0.025f * sin(s * 70f) * shake - 0.16f * bump(1.30f, 1.62f, s); g.right(hold(0.55f, 0.75f, 1.2f, 1.4f, s), 0.22f, 0.84f - 0.24f * smooth(1.14f, 1.24f, s)); g.sleepy = 0.4f * hold(1.45f, 1.55f, 2.0f, 2.3f, s); g.lean = 0.10f * u - 0.10f * bump(1.4f, 1.9f, s); g.lookX = 0.3f * sin((s - 1.5f) * 6f) * hold(1.5f, 1.6f, 2.1f, 2.3f, s); g.blush = 0.8f }
            Act.Carry -> Unit
        }
        g.arm = g.arm.coerceAtLeast(0f)
    }

    /** Speech has a beat even where its sound can't be measured: words, and the breaths between them. */
    fun talk(s: Float): Float { val w = max(0f, sin(s * 13.1f)) * (0.6f + 0.4f * sin(s * 5.3f + 1f)); return (w * if (sin(s * 1.9f) > -0.8f) 1f else 0.1f).coerceIn(0f, 1f) }
}
