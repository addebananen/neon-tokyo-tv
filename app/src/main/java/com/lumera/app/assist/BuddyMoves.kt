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
            Act.Leave -> { g.happy = if (s < 0.24f) 1f else 0f; g.open = if (s < 0.24f) 1f else 0f; g.tall = if (s < 0.14f) 0.80f else 1.3f; g.right(if (s < 0.3f) 1f else 0f, 0.95f, -0.45f); if (s > 0.16f) { g.y = -4.2f; g.hard = 1.5f } }
            // a hand behind its ear, leaning in: every word moves it
            Act.Listen -> { g.wide = 0.55f + level * 0.5f; g.stir = 0.04f + level * 0.50f; g.tall = 1.02f + level * 0.09f; g.glow = 0.55f + level * 0.7f; g.size = 1.03f + level * 0.05f; g.lookY = 0.06f; g.lookX = 0.22f; g.lean = 0.20f + 0.05f * sin(s * 0.9f); g.smile = 0.7f; g.mouth = 0.10f * level; g.right(smooth(0.05f, 0.25f, s), 0.90f, -0.30f - 0.05f * level) }
            // a hand at its chin, its eyes up in the corner; then the other corner
            Act.Think -> { val side = cos(s * 1.9f); g.lookX = 0.75f * (side * 1.6f).coerceIn(-1f, 1f); g.lookY = -0.80f; g.lean = 0.14f * side; g.smile = -0.15f; g.glow = 0.5f + 0.2f * sin(s * 5f); g.right(smooth(0.05f, 0.25f, s), 0.34f, 0.60f + 0.03f * sin(s * 9f)); g.stir = 0.06f }
            Act.Talk -> { val w = talk(s); g.mouth = 0.12f + 0.9f * w; g.tall = 1f + 0.06f * w; g.glow = 0.45f + 0.5f * w; g.lookY = 0.02f - 0.08f * w; g.lean = 0.14f * sin(s * 1.7f); g.smile = 0.9f; val k = (s * 0.42f) % 1f; g.happy = if (k > 0.80f) 1f else 0f; val b = sin(s * 3.1f); g.left(smooth(0.1f, 0.3f, s), -0.90f, 0.30f - 0.22f * max(0f, b)); g.right(smooth(0.1f, 0.3f, s), 0.90f, 0.30f - 0.22f * max(0f, -b)) }
            // right away: a nod and a small thumb
            Act.Nod -> { g.y = 0.16f * bump(0.05f, 0.30f, s) - 0.18f * bump(0.30f, 0.56f, s); g.tall = 1f - 0.20f * bump(0.05f, 0.30f, s) + 0.10f * bump(0.28f, 0.5f, s) - 0.10f * bump(0.56f, 0.74f, s); g.happy = if (s in 0.12f..1.05f) 1f else 0f; g.smile = 1f; g.right(hold(0.22f, 0.36f, 0.95f, 1.15f, s), 0.92f, 0.05f) }

            // it reaches over the edge, pulls a clock down by its thread, winds it, and pats it where it stays
            Act.Timer, Act.Alarm -> {
                g.tall = 1f + 0.26f * bump(0.02f, 0.40f, s) - 0.22f * bump(0.42f, 0.66f, s); g.y = -0.12f * bump(0.05f, 0.40f, s)
                val wind = smooth(0.72f, 1.34f, s) * TAU
                when {
                    s < 0.42f -> g.right(1f, 0.82f, -1.05f)
                    s < 0.72f -> g.right(1f, 1.02f, -0.15f)
                    s < 1.36f -> g.right(1f, 1.62f + 0.42f * sin(wind), -0.05f - 0.42f * cos(wind))
                    s < 1.85f -> g.right(1f, 1.35f, 0.05f)
                    s < 2.22f -> g.right(1f, 1.60f, -0.30f + 0.12f * abs(sin((s - 1.85f) * 9f)))
                    else -> g.right(0f, 0.9f, 0.3f)
                }
                g.lookX = if (s < 0.45f) 0.45f else if (s < 0.72f) 0.8f else if (s < 1.35f) 0.72f + 0.26f * sin(wind) else if (s < 2.4f) 0.9f else 0f
                g.lookY = if (s < 0.45f) -0.95f else if (s < 0.72f) 0f else if (s < 1.35f) -0.26f * cos(wind) else 0f
                g.x = 0.18f * bump(1.30f, 1.70f, s); g.lean = 0.22f * hold(0.5f, 0.8f, 1.5f, 1.9f, s)
                g.mouth = if (s in 0.72f..1.34f) 0.22f else 0f; g.smile = if (s in 0.72f..1.34f) 0.1f else 1f; g.happy = if (s in 1.9f..2.9f) 1f else 0f
            }
            // a slip of paper comes down; it is read, folded and eaten, to be kept
            Act.Remind -> { g.lookX = 0.50f * (1f - smooth(0.7f, 1.0f, s)); g.lookY = -0.75f + 0.85f * smooth(0.25f, 0.9f, s); g.tall = 1f + 0.10f * bump(0f, 0.3f, s) - 0.22f * bump(1.12f, 1.36f, s); g.both(hold(0.45f, 0.6f, 1.15f, 1.35f, s), 0.50f - 0.24f * smooth(0.8f, 1.05f, s), 0.42f); g.mouth = 1.1f * hold(0.86f, 0.98f, 1.12f, 1.20f, s) + (if (s in 1.22f..1.9f) 0.16f * abs(sin((s - 1.22f) * 14f)) else 0f); g.glow = 0.4f + 0.7f * bump(1.1f, 1.8f, s); g.happy = if (s in 1.22f..2.5f) 1f else 0f; g.blush = 0.55f + 0.35f * smooth(1.2f, 1.6f, s) }
            // the day's leaf is held up beside it
            Act.Calendar -> { g.lookX = 0.85f * hold(0.1f, 0.4f, 1.6f, 1.9f, s); g.lookY = -0.55f + 0.55f * smooth(0.25f, 0.7f, s); g.tall = 1f + 0.10f * bump(0f, 0.3f, s) - 0.10f * bump(0.6f, 0.8f, s); g.right(hold(0.35f, 0.55f, 2.6f, 2.9f, s), 1.12f, 0.24f); g.lean = -0.16f * hold(0.4f, 0.7f, 2.5f, 2.9f, s); g.happy = if (s in 2.0f..2.9f) 1f else 0f; g.smile = 0.9f }
            // it jumps up and down with both hands in the air: now, now!
            Act.Ring -> { val b = 0.5f + 0.5f * cos((s % 1.6f) / 1.6f * TAU); val hop = abs(sin(s * 5.5f)); g.lean = 0.55f * sin(s * 11f) * b; g.y = ROOMY - 0.42f * hop * b; g.tall = 1f + 0.10f * hop - 0.08f * (1 - hop); g.wide = 0.8f; g.mouth = 0.55f + 0.4f * b; g.smile = 1f; g.both(1f, 0.95f, -0.62f + 0.22f * sin(s * 22f) * b); g.glow = 0.7f + 0.5f * b; g.hard = 2f }

            // the room's light is breathed in and kept; let out again, it fills the room
            Act.LightsOut -> { val i = smooth(0f, 0.85f, s); g.size = 1f + 0.24f * i * (1f - smooth(0.9f, 1.15f, s)); g.tall = 1f + 0.06f * i - 0.22f * bump(0.9f, 1.2f, s); g.glow = 0.35f + 0.8f * i - 1.13f * smooth(0.98f, 1.25f, s); g.dim = if (s > 0.95f) 1f else 0f; g.open = if (s in 0.15f..0.95f || s in 2.25f..2.55f) 0f else 1f; g.mouth = 0.6f * hold(0.04f, 0.16f, 0.82f, 0.92f, s); g.smile = if (s < 0.95f) 0f else 0.7f; g.lookX = if (s in 1.35f..1.8f) -0.8f else if (s in 1.8f..2.2f) 0.8f else 0f; g.lookY = if (s > 1f) 0.1f else -0.2f; g.both(hold(0.9f, 1.0f, 1.5f, 1.8f, s), 0.20f, 0.36f) }
            Act.LightsOn -> { g.dim = if (s < 0.33f) 1f else 0f; g.size = 1f - 0.16f * bump(0f, 0.35f, s) + 0.18f * bump(0.35f, 0.75f, s); g.glow = 0.3f + 1.1f * smooth(0.3f, 0.5f, s) - 0.7f * smooth(0.8f, 1.9f, s); g.open = if (s in 0.05f..0.34f) 0f else 1f; g.wide = 0.8f * bump(0.34f, 1.2f, s); g.stars = hold(0.4f, 0.6f, 1.3f, 1.6f, s); g.tall = 1f - 0.16f * bump(0.05f, 0.3f, s) + 0.18f * bump(0.33f, 0.6f, s); g.mouth = 0.8f * hold(0.34f, 0.46f, 1.0f, 1.3f, s); g.smile = 1f; g.both(hold(0.32f, 0.45f, 1.1f, 1.4f, s), 1.0f, -0.55f) }
            // it sings out; or a finger to its lips
            Act.Louder -> { val k = hold(0.1f, 0.3f, 1.2f, 1.6f, s); g.size = 1f + 0.14f * k; g.mouth = (0.75f + 0.25f * sin(s * 18f)) * k; g.smile = 0.9f; g.happy = if (s in 0.1f..1.5f) 1f else 0f; g.lean = 0.22f * sin(s * 7f) * k; g.both(k, 0.52f, 0.36f) }
            Act.Quieter -> { val k = hold(0.1f, 0.3f, 1.3f, 1.7f, s); g.size = 1f - 0.10f * k; g.tall = 1f - 0.06f * k; g.mouth = 0.10f * k; g.smile = 0.1f; g.sleepy = 0.45f * k; g.right(k, 0.05f, 0.44f); g.lookX = 0.15f; g.lean = 0.14f * k }

            // it hugs itself, turns in the air, and lands among stars
            Act.Love -> { val j = bump(0.34f, 0.90f, s); g.both(1f - smooth(2.3f, 2.5f, s), if (s < 0.34f) 0.34f else if (s < 1.5f) 1.0f else 0.42f, if (s < 0.34f) 0.46f else if (s < 1.5f) -0.62f else 0.44f); g.y = ROOMY - 0.95f * j + 0.12f * bump(0.90f, 1.12f, s) - 0.16f * bump(1.12f, 1.36f, s); g.tall = 1f - 0.26f * bump(0.10f, 0.36f, s) + 0.12f * j - 0.20f * bump(0.90f, 1.10f, s); g.turn = TAU * smooth(0.36f, 0.90f, s); g.happy = if (s in 1.35f..2.6f || s < 0.34f) 1f else 0f; g.stars = hold(0.5f, 0.8f, 1.2f, 1.35f, s); g.mouth = 0.85f * hold(0.34f, 0.5f, 1.5f, 1.8f, s); g.smile = 1f; g.blush = 1f; g.glow = 0.5f + 0.7f * bump(0.2f, 1.6f, s) }
            Act.Like -> { g.y = -0.34f * bump(0.12f, 0.46f, s) + 0.08f * bump(0.46f, 0.62f, s); g.tall = 1f - 0.18f * bump(0f, 0.16f, s) + 0.08f * bump(0.14f, 0.4f, s) - 0.12f * bump(0.46f, 0.62f, s); g.happy = if (s in 0.1f..1.6f) 1f else 0f; g.smile = 1f; g.blush = 0.8f; g.both(hold(0.1f, 0.2f, 1.1f, 1.4f, s), 0.26f + 0.16f * abs(cos(s * 12f)), 0.44f); g.glow = 0.4f + 0.4f * bump(0.1f, 1f, s) }
            // it tastes it, makes a face, and flicks it away
            Act.NoLove -> { g.lookX = if (s < 0.7f) -0.9f else 0.3f; val shake = (1f - smooth(1.5f, 1.8f, s)) * smooth(0.5f, 0.6f, s); g.lean = 0.16f * sin(s * 13f) * (if (s < 1.0f) shake else 0f) - 0.3f * bump(1.0f, 1.3f, s); g.open = if (s in 0.35f..0.95f) 0f else 0.8f; g.smile = -0.9f; g.blush = 0.2f; g.glow = 0.25f; g.left(hold(0.1f, 0.2f, 1.3f, 1.6f, s), if (s < 0.95f) -0.72f else if (s < 1.08f) -0.55f else -1.25f, if (s < 1.08f) 0.15f else -0.10f); g.tall = 1f - 0.06f * shake }
            // its head on one side, a hand at its cheek, one eye larger: say that again?
            Act.Lost -> { val k = hold(0f, 0.25f, 2.0f, 2.3f, s); g.lean = -0.50f * k; g.odd = 0.9f * k; g.lookY = -0.10f * k; g.smile = -0.35f * k; g.mouth = 0.14f * k; g.y = 0.06f * k; g.left(k, -0.62f, 0.52f); g.blush = 0.6f }
            // it winds itself back
            Act.Undo -> { g.turn = -TAU * smooth(0.10f, 0.66f, s); g.tall = 1f - 0.18f * bump(0f, 0.18f, s) - 0.14f * bump(0.66f, 0.9f, s); g.both(hold(0.05f, 0.2f, 0.6f, 0.8f, s), 1.0f, 0.1f); g.happy = if (s in 0.72f..1.5f) 1f else 0f; g.smile = 0.9f }

            // the sun comes up beside it, and it puts on its sunglasses
            Act.Sun -> { g.lookY = -0.55f + 0.5f * smooth(0.6f, 0.9f, s); g.lookX = 0.5f * (1f - smooth(0.6f, 0.9f, s)); g.sleepy = 0f; g.open = if (s in 0.45f..0.8f) 0.5f else 1f; g.glow = 0.35f + 0.6f * smooth(0.2f, 1f, s); g.smile = 1f; g.both(hold(0.8f, 0.95f, 1.45f, 1.7f, s), 0.72f, 0.02f); g.lean = 0.16f * smooth(1.4f, 1.7f, s) + 0.08f * sin(s * 2.2f) * smooth(1.6f, 2f, s); g.tall = 1f - 0.08f * bump(1.2f, 1.45f, s) }
            // under a very small umbrella
            Act.Rain -> { val up = smooth(0.15f, 0.45f, s); g.y = ROOMY + 0.05f; g.lookY = -0.7f * (1f - smooth(1.0f, 1.3f, s)) + 0.05f; g.lookX = 0.25f * sin(s * 1.4f); g.right(up, 0.88f, 0.18f + 0.03f * sin(s * 3f)); g.lean = -0.10f + 0.06f * sin(s * 1.5f); g.smile = 0.6f; g.happy = if (s % 4.2f > 2.9f) 1f else 0f }
            // it catches the flakes with its mouth, until there is a cap of snow to shake off
            Act.Snow -> { val k = s % SNOW; val shake = bump(SNOW - 0.75f, SNOW, k); g.y = ROOMY; g.lookY = -0.75f; g.lookX = 0.35f * sin(k * 1.7f) * (1f - shake); g.mouth = (0.55f + 0.2f * sin(k * 3f)) * hold(0.5f, 0.8f, 3.2f, 3.6f, k); g.smile = 0.9f; g.lean = 0.8f * sin(k * 34f) * shake; g.open = if (shake > 0.15f) 0f else 1f; g.both(hold(0.4f, 0.7f, 3.4f, 3.8f, k), 0.62f, 0.34f); g.size = 0.97f; g.blush = 0.95f; g.hard = 1f + shake }
            Act.Cloud -> { g.y = ROOMY; g.lookY = -0.65f; g.lookX = -0.7f + 1.3f * smooth(0f, 2.2f, s); g.smile = 0.35f; g.left(hold(2.3f, 2.5f, 3.3f, 3.6f, s), -0.5f, -0.35f) }
            // leaning into it, hands out, what it has on its head flat back
            Act.Wind -> { val gust = 0.84f + 0.16f * sin(s * 2.7f) * sin(s * 1.1f); g.x = 0.10f * gust; g.lean = -0.40f * gust; g.open = 0.55f; g.sleepy = 0.15f; g.smile = -0.2f; g.stir = 0.10f * gust; g.wind = gust; g.both(smooth(0.1f, 0.4f, s), 0.92f, 0.10f); g.ly = -0.02f; g.ry = 0.35f }
            // it counts the clouds, there is a flash, and it is very small for a while
            Act.Storm -> { val k = s % STORM; val scare = hold(1.30f, 1.36f, 2.5f, 3.1f, k); g.y = ROOMY + 0.16f * scare; g.lookY = -0.7f * (1f - scare); g.tall = 1f - 0.20f * scare; g.size = 1f - 0.10f * scare; g.open = if (k in 1.36f..2.0f) 0f else 1f; g.wide = 0.8f * hold(2.0f, 2.1f, 3.0f, 3.4f, k); g.x = 0.035f * sin(s * 60f) * scare; g.both(scare, 0.52f, -0.16f); g.smile = 0.3f - 0.9f * scare; g.mouth = 0.35f * hold(1.30f, 1.36f, 1.6f, 1.8f, k); g.lookX = if (k in 2.1f..2.5f) -0.8f else if (k in 2.5f..2.9f) 0.8f else 0f; g.hard = 1f + scare }
            // it melts a little, and fans itself
            Act.Hot -> { val m = smooth(0.1f, 1.0f, s); g.tall = 1f - 0.20f * m + 0.02f * sin(s * 3f); g.size = 1f + 0.05f * m; g.y = 0.16f * m; g.sleepy = 0.5f * m; g.mouth = 0.35f * m * (0.7f + 0.3f * sin(s * 5f)); g.smile = 0.2f; g.blush = 0.55f + 0.65f * m; g.right(smooth(0.5f, 0.7f, s), 0.95f, -0.05f); g.lean = 0.10f * sin(s * 1.3f); g.fan = smooth(0.5f, 0.7f, s) }
            // a scarf, and chattering teeth
            Act.Cold -> { g.x = 0.028f * sin(s * 52f) * (1f - hold(1.9f, 2.1f, 3.0f, 3.3f, s % 4f)); g.tall = 0.94f; g.size = 0.96f; g.both(smooth(0.3f, 0.5f, s), 0.30f + 0.03f * sin(s * 26f), 0.66f); g.smile = -0.1f; g.mouth = 0.10f + 0.05f * sin(s * 52f); g.blush = 1f; g.happy = if (s % 4f in 2.0f..3.1f) 1f else 0f; g.hard = 1.6f }
            // a yawn, a nightcap, and a bubble that comes and goes with its breath
            Act.Night -> { g.hat = smooth(0.95f, 1.1f, s); g.open = if (s < 0.25f) 0.8f else if (s < 0.95f) 0f else if (s < 1.7f) 1f else 0f; g.sleepy = if (s in 0.9f..1.8f) 0.55f else 0f; g.mouth = 0.95f * hold(0.25f, 0.45f, 0.75f, 0.95f, s); g.smile = 0.5f; g.right(hold(0.3f, 0.42f, 0.85f, 1.0f, s), 0.26f, 0.44f); val br = sin((s - 1.7f) * 1.9f); g.tall = 1f + 0.18f * bump(0.2f, 0.95f, s) - 0.05f * smooth(1.6f, 2f, s) + 0.05f * br * smooth(1.8f, 2.4f, s); g.y = 0.12f * smooth(1.5f, 2f, s); g.glow = 0.4f - 0.25f * smooth(1f, 2.6f, s); g.lean = 0.24f * smooth(1.6f, 2.3f, s); g.blush = 0.8f }
            // it stretches as far as it goes, and there is the day
            Act.Morning -> { val st = hold(0.3f, 0.75f, 1.25f, 1.45f, s); g.open = if (s < 1.35f) 0f else 1f; g.sleepy = 0.3f * (1f - smooth(1.4f, 1.9f, s)); g.tall = 1f - 0.14f * bump(0f, 0.3f, s) + 0.34f * st - 0.16f * bump(1.38f, 1.62f, s); g.both(hold(0.2f, 0.45f, 2.7f, 3.0f, s), if (s < 1.4f) 0.62f else 0.95f, if (s < 1.4f) -1.02f else 0.0f - 0.25f * abs(sin((s - 1.4f) * 7f))); g.mouth = 0.85f * hold(0.35f, 0.6f, 1.15f, 1.3f, s) + 0.5f * hold(1.5f, 1.65f, 2.2f, 2.5f, s); g.smile = if (s < 1.35f) 0.2f else 1f; g.happy = if (s > 2.0f && s < 3.2f) 1f else 0f; g.wide = 0.5f * bump(1.4f, 2.0f, s); g.glow = 0.35f + 0.55f * smooth(1.1f, 1.8f, s) }

            // thrown, watched, and caught on its head
            Act.Coin -> { g.y = ROOMY; g.tall = 1f - 0.24f * bump(0f, 0.2f, s) + 0.16f * bump(0.18f, 0.4f, s) - 0.16f * bump(1.02f, 1.24f, s); g.right(hold(0.02f, 0.1f, 0.4f, 0.6f, s), 0.55f, if (s < 0.16f) 0.25f else -0.95f); g.lookY = -1f * hold(0.12f, 0.2f, 1.0f, 1.2f, s); g.mouth = 0.45f * hold(0.25f, 0.4f, 1.05f, 1.2f, s); g.wide = 0.6f * bump(0.2f, 1.1f, s); g.happy = if (s in 1.25f..2.6f) 1f else 0f; g.smile = 1f; g.hat = hold(0.04f, 0.14f, 2.25f, 2.45f, s) }
            // it is the die itself
            Act.Dice -> { g.boxy = hold(0f, 0.2f, 1.7f, 2f, s); g.turn = TAU * smooth(0.1f, 0.75f, s); g.y = -0.60f * bump(0.1f, 0.55f, s) - 0.16f * bump(0.55f, 0.8f, s); g.hat = g.boxy; g.happy = if (s > 1.9f) 1f else 0f }
            // it waves
            Act.Me, Act.Hello -> { g.y = -0.26f * bump(0.10f, 0.42f, s); g.tall = 1f - 0.16f * bump(0f, 0.16f, s) + 0.08f * bump(0.12f, 0.4f, s) - 0.10f * bump(0.42f, 0.6f, s); val k = hold(0.12f, 0.26f, 1.75f, 2.0f, s); g.right(k, 1.02f + 0.12f * sin(s * 14f), -0.42f); g.lean = 0.16f * k + 0.05f * sin(s * 7f) * k; g.mouth = 0.65f * hold(0.16f, 0.28f, 0.7f, 0.9f, s); g.smile = 1f; g.happy = if (s in 0.75f..1.8f) 1f else 0f; g.blush = 0.75f; g.glow = 0.4f + 0.5f * bump(0.2f, 1f, s) }
            Act.Bye -> { val k = hold(0.05f, 0.18f, 1.9f, 2.1f, s); g.right(k, 1.02f + 0.13f * sin(s * 12f), -0.42f); g.lean = 0.18f * k; g.smile = 0.9f; g.sleepy = 0.3f * smooth(0.9f, 1.4f, s); g.happy = if (s in 0.3f..1.1f) 1f else 0f; g.blush = 0.8f }
            // a deep bow
            Act.Thanks -> { val k = hold(0.15f, 0.4f, 0.85f, 1.15f, s); g.tall = 1f - 0.26f * k; g.y = 0.16f * k; g.lookY = 0.8f * k; g.both(hold(0.05f, 0.2f, 1.9f, 2.2f, s), 0.18f, 0.52f); g.happy = if (s in 0.2f..2.2f) 1f else 0f; g.blush = 1.1f; g.smile = 1f; g.glow = 0.35f + 0.5f * smooth(0.9f, 1.3f, s) }
            // oh, stop it
            Act.Shy -> { val k = hold(0.1f, 0.35f, 2.2f, 2.6f, s); g.lean = (-0.28f + 0.16f * sin(s * 5f)) * k; g.both(k, 0.70f, 0.52f); g.blush = 0.5f + 0.7f * k; g.happy = if (s in 0.2f..1.3f) 1f else 0f; g.lookX = -0.6f * k; g.lookY = 0.35f * k; g.smile = 0.9f; g.tall = 1f - 0.07f * k }
            Act.Laugh -> { val k = hold(0.05f, 0.2f, 1.9f, 2.3f, s); val ha = abs(sin(s * 10.5f)); g.y = -0.14f * ha * k; g.tall = 1f + (0.08f * ha - 0.06f) * k; g.mouth = (0.65f + 0.35f * ha) * k; g.smile = 1.1f; g.happy = k; g.both(k, 0.52f, 0.66f); g.lean = 0.16f * sin(s * 2.6f) * k; g.blush = 0.95f }

            // popcorn, one after the other, with its eyes on the picture
            Act.Film -> { val eat = (s - 0.7f) / 0.62f; val u = Buddy.frac(eat); val on = s in 0.7f..2.56f; g.left(hold(0.15f, 0.35f, 2.9f, 3.2f, s), -0.66f, 0.70f); g.right(hold(0.35f, 0.5f, 2.7f, 3.0f, s), if (on && u > 0.45f) 0.14f else -0.10f, if (on && u > 0.45f) 0.38f else 0.66f); g.mouth = if (on) (if (u in 0.38f..0.62f) 0.7f else if (u > 0.62f || u < 0.2f) 0.14f * abs(sin(s * 24f)) else 0.05f) else 0f; g.lookX = 0.75f; g.lookY = -0.1f; g.wide = 0.3f; g.smile = 0.9f; g.happy = if (s > 2.55f) 1f else 0f; g.tall = 1f - 0.10f * bump(0.15f, 0.4f, s); g.blush = 0.8f }
            // it leans into every turn, its tongue out
            Act.Game -> { val k = hold(0.15f, 0.35f, 2.7f, 3.0f, s); val w = sin(s * 5.2f); g.both(k, 0.42f, 0.60f); g.ly += 0.06f * w * k; g.ry -= 0.06f * w * k; g.lean = 0.34f * w * k * (if (s < 2.2f) 1f else 0.3f); g.lookX = 0.35f * w; g.lookY = -0.05f; g.tongue = if (s in 0.5f..2.1f) 1f else 0f; g.smile = 0.8f; g.y = -0.20f * bump(2.2f, 2.5f, s); g.happy = if (s > 2.15f && s < 3.0f) 1f else 0f; g.mouth = 0.6f * hold(2.15f, 2.25f, 2.6f, 2.8f, s); g.stars = 0f }
            // it knocks on a small screen until somebody is home
            Act.Pc -> { g.lookX = 0.9f * hold(0.1f, 0.3f, 1.9f, 2.2f, s); g.lookY = 0.05f; val kn = if (s in 0.55f..1.25f) abs(sin((s - 0.55f) / 0.7f * 3 * PI.toFloat())) else 0f; g.right(hold(0.3f, 0.48f, 1.3f, 1.5f, s), 0.92f + 0.20f * kn, 0.05f); g.lean = 0.10f + 0.10f * kn; g.wide = 0.7f * hold(1.3f, 1.42f, 1.8f, 2.2f, s); g.mouth = 0.4f * hold(1.32f, 1.42f, 1.7f, 1.9f, s); g.smile = 0.9f; g.happy = if (s in 1.9f..2.8f) 1f else 0f; g.y = -0.14f * bump(1.32f, 1.6f, s) }
            // through a glass far too large for it
            Act.Search -> { val u = 0.5f - 0.5f * cos((s - 0.35f).coerceAtLeast(0f) * 2.5f); g.right(hold(0.1f, 0.3f, 2.8f, 3.1f, s), 0.98f, 0.55f); g.x = -0.16f + 0.32f * u; g.lean = -0.20f + 0.40f * u; g.lookX = -0.5f + 1.0f * u; g.lookY = 0.10f; g.smile = 0.2f; g.odd = 0f; g.glass = hold(0.1f, 0.3f, 2.8f, 3.1f, s) }
            // it looks at the watch on its wrist, and then at you
            Act.Clock -> { val k = hold(0.1f, 0.3f, 2.1f, 2.4f, s); g.left(k, -0.62f, 0.74f); g.lookX = -0.65f * hold(0.1f, 0.3f, 1.1f, 1.3f, s); g.lookY = 0.75f * hold(0.1f, 0.3f, 1.1f, 1.3f, s); g.lean = -0.16f * k; g.right(hold(1.25f, 1.4f, 2.1f, 2.4f, s), 0.95f, -0.25f); g.mouth = 0.4f * bump(1.25f, 1.7f, s); g.smile = 0.9f; g.happy = if (s in 1.7f..2.5f) 1f else 0f }
            // reading glasses, and a line at a time
            Act.Read -> { val k = hold(0.1f, 0.35f, 2.4f, 2.7f, s); g.both(k, 0.46f, 0.58f); g.lookY = 0.55f * k; g.lookX = (-0.6f + 1.2f * Buddy.frac((s - 0.5f).coerceAtLeast(0f) * 1.35f)) * k; g.mouth = 0.10f * k * abs(sin(s * 15f)); g.smile = 0.4f; g.happy = if (s > 2.3f) 1f else 0f; g.lean = 0.04f }
            // stop: both hands up, not breathing
            Act.Pause -> { val k = hold(0.05f, 0.16f, 1.3f, 1.6f, s); g.both(k, 0.98f, 0.02f); g.tall = 1f + 0.10f * k - 0.16f * bump(0f, 0.12f, s); g.wide = 0.5f * k; g.smile = 0.1f; g.mouth = 0.12f * k; g.hard = 1.6f }
            // and off it goes
            Act.Play -> { g.x = -0.18f * bump(0f, 0.24f, s) + 0.34f * bump(0.22f, 0.7f, s); g.lean = -0.25f * bump(0f, 0.24f, s) + 0.45f * bump(0.22f, 0.7f, s); g.tall = 1f - 0.14f * bump(0f, 0.22f, s); g.right(hold(0.18f, 0.28f, 1.1f, 1.4f, s), 1.12f, -0.05f); g.mouth = 0.7f * hold(0.2f, 0.3f, 0.9f, 1.2f, s); g.smile = 1f; g.happy = if (s in 0.7f..1.6f) 1f else 0f }
            Act.Skip -> { val run = hold(0.15f, 0.3f, 0.95f, 1.2f, s); g.lean = -0.2f * bump(0f, 0.18f, s) + 0.55f * run; g.x = 0.24f * run; g.y = -0.09f * abs(sin(s * 20f)) * run; g.lookX = 0.9f * run; g.both(run, 0.85f, 0.35f); g.lx += 0.22f * sin(s * 20f) * run; g.rx += 0.22f * sin(s * 20f) * run; g.sleepy = 0.25f * run; g.smile = 0.8f; g.happy = if (s > 1.1f) 1f else 0f }
            Act.Back -> { val run = hold(0.15f, 0.3f, 0.95f, 1.2f, s); g.lean = 0.2f * bump(0f, 0.18f, s) - 0.55f * run; g.x = -0.24f * run; g.y = -0.09f * abs(sin(s * 20f)) * run; g.lookX = -0.9f * run; g.both(run, 0.85f, 0.35f); g.lx -= 0.22f * sin(s * 20f) * run; g.rx -= 0.22f * sin(s * 20f) * run; g.smile = 0.8f; g.happy = if (s > 1.1f) 1f else 0f }
            // it goes in a book with everything else worth keeping
            Act.Save -> { g.both(hold(0.1f, 0.3f, 2.1f, 2.4f, s), 0.44f, 0.60f); g.lookY = 0.55f * hold(0.1f, 0.3f, 1.2f, 1.4f, s); g.tall = 1f - 0.14f * bump(1.05f, 1.28f, s); g.happy = if (s in 1.25f..2.4f) 1f else 0f; g.smile = 1f; g.y = -0.10f * bump(1.25f, 1.5f, s); g.blush = 0.8f }
            // there!
            Act.Done -> { g.y = -0.44f * bump(0.16f, 0.54f, s) + 0.06f * bump(0.54f, 0.7f, s); g.tall = 1f - 0.20f * bump(0f, 0.2f, s) + 0.10f * bump(0.16f, 0.5f, s) - 0.16f * bump(0.54f, 0.74f, s); g.both(hold(0.14f, 0.26f, 1.5f, 1.8f, s), 0.95f, if (s < 1.0f) -0.70f else 0.20f); g.mouth = 0.8f * hold(0.16f, 0.28f, 0.9f, 1.1f, s); g.smile = 1f; g.happy = if (s in 0.3f..1.9f) 1f else 0f; g.blush = 0.8f }
            // it could not, and it is sorry
            Act.Sorry -> { val k = hold(0.1f, 0.4f, 2.1f, 2.5f, s); g.tall = 1f - 0.12f * k; g.y = 0.10f * k; g.lean = 0.14f * sin(s * 2.2f) * k; g.lookY = 0.5f * k; g.lookX = 0.35f * sin(s * 2.2f) * k; g.smile = 0.6f - 1.4f * k; g.wide = 0.35f * k; g.both(k, 0.17f + 0.05f * abs(sin(s * 6f)), 0.70f); g.glow = 0.24f; g.blush = 0.65f; g.down = k }
            // a paper hat and everything in the air
            Act.Party -> { val j = abs(sin(s * 5.4f)); g.hat = smooth(0.1f, 0.22f, s) * (1f - smooth(3.3f, 3.5f, s)); g.y = ROOMY * 0.7f - 0.30f * j * (1f - smooth(2.6f, 3.0f, s)); g.tall = 1f + 0.08f * j - 0.06f; g.both(hold(0.15f, 0.3f, 2.9f, 3.2f, s), 0.95f, -0.55f + 0.18f * sin(s * 10.8f)); g.mouth = 0.8f * hold(0.2f, 0.3f, 2.4f, 2.8f, s); g.smile = 1f; g.happy = if (s in 0.5f..1.5f || s > 2.4f) 1f else 0f; g.stars = hold(1.5f, 1.65f, 2.3f, 2.4f, s); g.blush = 1f; g.glow = 0.7f; g.hard = 1.4f }
            // side to side on the beat, a turn on the eighth
            Act.Dance -> { val n = s / BEAT; val b = Buddy.frac(n); val side = if (n.toInt() % 2 == 0) 1f else -1f; val down = (1f - b).pow(2); g.tall = 1f - 0.16f * down + 0.06f * (1f - down); g.lean = 0.34f * side * smooth(0f, 0.5f, b); g.x = 0.20f * side * smooth(0f, 0.6f, b) - 0.20f * side * (1f - smooth(0f, 0.6f, b)) * (if (s > BEAT) 1f else 0f); g.y = -0.16f * bump(0.1f, 0.9f, b); g.left(1f, -0.88f, if (side < 0) -0.45f else 0.25f); g.right(1f, 0.88f, if (side > 0) -0.45f else 0.25f); val bar = n % 8f; if (bar > 6.9f) g.spin = TAU * smooth(6.95f, 7.95f, bar); g.happy = if (n.toInt() % 4 < 3) 1f else 0f; g.smile = 1f; g.mouth = 0.4f * (if (n.toInt() % 4 == 3) 1f else 0f); g.blush = 0.8f; g.hard = 1.5f }
            Act.Yawn -> { val k = hold(0.15f, 0.55f, 1.3f, 1.6f, s); g.open = if (s in 0.3f..1.5f) 0f else 0.9f; g.mouth = 0.95f * k; g.smile = 0.3f; g.tall = 1f + 0.16f * k - 0.10f * bump(1.5f, 1.8f, s); g.right(hold(0.3f, 0.5f, 1.3f, 1.55f, s), 0.30f, 0.46f); g.sleepy = 0.4f * hold(1.5f, 1.6f, 2.0f, 2.4f, s); g.lean = 0.08f * k; g.blush = 0.8f }
            Act.Carry -> Unit
        }
        g.arm = g.arm.coerceAtLeast(0f)
    }

    /** Speech has a beat even where its sound can't be measured: words, and the breaths between them. */
    fun talk(s: Float): Float { val w = max(0f, sin(s * 13.1f)) * (0.6f + 0.4f * sin(s * 5.3f + 1f)); return (w * if (sin(s * 1.9f) > -0.8f) 1f else 0.1f).coerceIn(0f, 1f) }
}
