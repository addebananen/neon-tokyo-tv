package com.lumera.app.assist

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * What each act of [BuddyMoves] sounds like: written as a small score on the act's own clock, so a
 * sound falls where the hand, the foot or the hat does, and played by a handful of instruments made
 * here (no files): a drop of water, a small glass bell, a soft marimba, moving air, a knock, and its
 * own little voice, which only ever hums. All of it stands in D, as the bell of a timer does, and is
 * as quiet as the rest of the system's sounds.
 */
internal object BuddyScore {
    const val RATE = 44_100
    private const val D4 = 293.66f; private const val FS4 = 369.99f; private const val A4 = 440f; private const val B4 = 493.88f
    private const val D5 = 587.33f; private const val E5 = 659.26f; private const val FS5 = 739.99f; private const val A5 = 880f; private const val B5 = 987.77f
    private const val D6 = 1174.66f; private const val E6 = 1318.5f; private const val FS6 = 1479.98f; private const val A6 = 1760f

    /** The sound of [act] for one who moves at [tempo] and hums [pitch] times as high as Bluey; null: it is silent. */
    fun of(act: Act, tempo: Float = 1f, pitch: Float = 1f): FloatArray? = play(tempo, pitch) { score(act) }
    fun of(trip: TripKind, pitch: Float = 1f): FloatArray? = play(1f, pitch) { journey(trip) }

    private fun play(tempo: Float, pitch: Float, write: Band.() -> Unit): FloatArray? {
        val b = Band(tempo, pitch); b.write()
        return if (b.end <= 0f) null else b.finish()
    }

    private fun Band.score(a: Act) {
        when (a) {
            // (it never makes a sound while one is to be heard: nor in the moments just before and after)
            Act.Rest, Act.Listen, Act.Think, Act.Talk, Act.Ring, Act.Carry -> Unit
            // lets go of the edge, and lands in its own bounce
            Act.Enter -> { slide(0.06f, 0.20f, 900f, 420f, 0.10f); drop(0.28f, 400f, 0.50f, 0.13f); drop(0.37f, 640f, 0.20f) }
            Act.Leave -> { hum(0.02f, 0.13f, 820f, 720f, 0.17f, 'a'); hum(0.18f, 0.18f, 690f, 560f, 0.16f, 'a', 0.5f); drop(0.34f, 360f, 0.22f); slide(0.45f, 0.20f, 460f, 1500f, 0.14f); drop(0.66f, 1000f, 0.15f) }
            Act.Nod -> { wood(0.18f, A4, 0.34f); wood(0.36f, D5, 0.42f); pop(0.36f, 0.10f, 900f); hum(0.38f, 0.16f, 520f, 680f, 0.16f, 'm') }

            // the thread, the crank, three pats
            Act.Timer, Act.Alarm -> { slide(0.06f, 0.30f, 380f, 760f, 0.07f); air(0.34f, 0.26f, 2600f, 700f, 0.09f); tap(0.60f, 420f, 0.26f); bell(0.60f, D6, 0.10f, 6f)
                for (i in 0 until 10) tick(0.74f + 0.060f * i, 1500f + 70f * i, 0.16f); if (a == Act.Alarm) { for (i in 0 until 7) bell(1.36f + 0.042f * i, if (i % 2 == 0) A6 else FS6, 0.17f, 8f); hum(1.38f, 0.14f, 820f, 1080f, 0.18f, 'i'); tap(1.66f, 260f, 0.20f); air(1.74f, 0.40f, 5200f, 4200f, 0.10f); hum(2.28f, 0.16f, 560f, 700f, 0.12f, 'm') }
                else { bell(1.40f, D6, 0.20f, 4f); for (i in 0 until 2) tap(1.99f + 0.35f * i, 300f, 0.15f); hum(2.24f, 0.22f, 560f, 700f, 0.13f, 'm') } }
            // paper down, eaten, kept
            Act.Remind -> { air(0.05f, 0.38f, 3800f, 2200f, 0.07f); paper(0.44f, 0.24f); for (i in 0 until 3) tick(0.54f + 0.12f * i, 2100f, 0.06f); paper(0.86f, 0.26f); hum(0.94f, 0.12f, 500f, 640f, 0.11f, 'a'); drop(1.15f, 300f, 0.36f, 0.12f); slide(1.18f, 0.28f, 620f, 300f, 0.08f); bell(1.47f, A5, 0.20f, 2.4f); bell(1.56f, D6, 0.17f, 2.2f); for (i in 0 until 3) tap(1.83f + 0.22f * i, 280f, 0.12f); hum(1.98f, 0.28f, 620f, 560f, 0.13f, 'm') }
            Act.Calendar -> { air(0.10f, 0.40f, 3600f, 1800f, 0.07f); paper(0.50f, 0.28f); wood(0.99f, D5, 0.30f); tap(0.99f, 420f, 0.22f); wood(1.21f, A5, 0.30f); tap(1.21f, 420f, 0.20f); hum(1.44f, 0.20f, 600f, 780f, 0.15f, 'a'); paper(2.72f, 0.14f) }
            Act.Clock -> { for (i in 0 until 8) tick(0.26f + 0.25f * i, if (i % 2 == 0) 1500f else 1180f, 0.24f * (if (i > 3) 0.5f else 1f)); tap(0.55f, 420f, 0.18f); tap(0.75f, 420f, 0.18f); slide(0.94f, 0.14f, 420f, 700f, 0.07f); bell(1.06f, A5, 0.20f, 5f); hum(1.08f, 0.16f, 540f, 720f, 0.13f, 'a') }

            // the light is breathed in, and the room goes dark
            Act.LightsOut -> { air(0.05f, 0.82f, 500f, 2400f, 0.16f); drop(0.93f, 330f, 0.28f, 0.14f); for ((i, f) in listOf(A5, FS5, D5, A4).withIndex()) bell(0.95f + 0.13f * i, f, 0.16f - 0.02f * i, 3.2f) }
            Act.LightsOn -> { air(0.30f, 0.45f, 700f, 3600f, 0.12f); for ((i, f) in listOf(D5, FS5, A5, D6).withIndex()) bell(0.33f + 0.065f * i, f, 0.18f, 3f); hum(0.40f, 0.34f, 520f, 780f, 0.17f, 'o') }
            Act.Louder -> { for ((i, q) in listOf(0.14f to D5, 0.38f to FS5).withIndex()) { hum(q.first, 0.19f, q.second, q.second, 0.13f + 0.04f * i, 'a'); wood(q.first, q.second, 0.18f + 0.06f * i) }; for (f in listOf(D5, A5, D6)) bell(0.70f, f, 0.14f, 2.2f); hum(0.68f, 0.66f, A5, D6, 0.22f, 'a', 1.4f); tap(1.50f, 190f, 0.14f) }
            Act.Quieter -> { for ((i, f) in listOf(A5, FS5, D5).withIndex()) wood(0.10f + 0.13f * i, f, 0.22f - 0.07f * i); air(0.24f, 0.58f, 5600f, 4400f, 0.13f); tick(0.50f, 900f, 0.05f); tick(0.90f, 900f, 0.05f); drop(1.40f, 760f, 0.12f) }

            // up, round, and down among stars
            Act.Love -> { hum(0.10f, 0.20f, 480f, 560f, 0.14f, 'm'); slide(0.34f, 0.30f, 420f, 1250f, 0.14f); air(0.38f, 0.50f, 900f, 2600f, 0.09f); for ((i, f) in listOf(D5, FS5, A5, D6, FS6, A6).withIndex()) bell(0.58f + 0.070f * i, f, 0.17f, 3f); tap(0.93f, 190f, 0.26f); hum(0.62f, 0.30f, 700f, 1000f, 0.20f, 'a'); hum(1.42f, 0.44f, 720f, 600f, 0.16f, 'm', 0.6f) }
            Act.Like -> { slide(0.10f, 0.14f, 420f, 800f, 0.10f); for (i in 0 until 4) clap(0.22f + 0.262f * i, 0.16f); wood(0.26f, D5, 0.3f); wood(0.38f, A5, 0.3f); hum(0.26f, 0.18f, 560f, 760f, 0.16f, 'i') }
            Act.NoLove -> { hum(0.22f, 0.13f, 470f, 430f, 0.13f, 'm'); hum(0.52f, 0.34f, 520f, 330f, 0.19f, 'a', 1.6f); air(0.94f, 0.14f, 700f, 1800f, 0.10f); clap(1.06f, 0.34f); wood(1.06f, FS4, 0.26f); air(1.08f, 0.34f, 2600f, 700f, 0.13f); hum(1.46f, 0.26f, 560f, 470f, 0.13f, 'm', 0.6f) }
            Act.Lost -> { hum(0.14f, 0.34f, 440f, 740f, 0.19f, 'm'); wood(0.22f, A4, 0.2f); wood(0.42f, E5, 0.24f) }
            Act.Undo -> { slide(0.08f, 0.54f, 1100f, 380f, 0.10f); for ((i, f) in listOf(D6, A5, FS5, D5).withIndex()) wood(0.14f + 0.125f * i, f, 0.22f); tap(0.66f, 200f, 0.24f); hum(0.72f, 0.42f, 560f, 600f, 0.12f, 'u', 5f); drop(1.20f, 700f, 0.10f) }
            Act.Done -> { slide(0.14f, 0.18f, 400f, 900f, 0.11f); bell(0.28f, D5, 0.20f, 3f); bell(0.38f, A5, 0.20f, 3f); bell(0.50f, D6, 0.25f, 2.6f); hum(0.20f, 0.22f, 620f, 900f, 0.17f, 'i'); tap(0.58f, 190f, 0.20f) }
            Act.Sorry -> { hum(0.18f, 0.26f, 560f, 470f, 0.17f, 'u'); hum(0.52f, 0.46f, 460f, 350f, 0.17f, 'u', 0.8f); drop(0.36f, 700f, 0.16f); wood(0.20f, FS4, 0.16f); wood(0.54f, D4, 0.18f) }
            Act.Save -> { paper(0.18f, 0.22f); for (i in 0 until 5) bell(0.36f + 0.11f * i, listOf(A6, FS6, E6, D6, B5)[i], 0.09f, 7f); tap(1.12f, 240f, 0.38f); paper(1.10f, 0.20f); bell(1.26f, D5, 0.18f, 3f); bell(1.32f, A5, 0.18f, 3f); hum(1.46f, 0.50f, 640f, 540f, 0.15f, 'm', 0.8f) }

            // popcorn: a pop as it is taken, and a crunch
            Act.Film -> { paper(0.16f, 0.20f); slide(0.58f, 0.30f, 420f, 1100f, 0.08f); slide(0.88f, 0.24f, 1100f, 520f, 0.05f); pop(1.14f, 0.24f, 640f); for (j in 0 until 5) crunch(1.24f + 0.10f * j, 0.16f); slide(1.84f, 0.26f, 420f, 1100f, 0.08f); wood(2.28f, A5, 0.26f); hum(2.29f, 0.10f, 760f, 900f, 0.12f, 'i'); pop(2.60f, 0.26f, 760f); for (j in 0 until 4) crunch(2.68f + 0.09f * j, 0.15f); hum(2.74f, 0.32f, 660f, 560f, 0.14f, 'm', 0.5f) }
            Act.Game -> { val tune = listOf(D5, A5, FS5, D6, B5, A5, E5, FS5); for ((i, f) in tune.withIndex()) { chip(0.45f + 0.20f * i, f, 0.075f); tick(0.49f + 0.20f * i, 900f + 120f * (i % 3), 0.15f) }; for ((i, f) in listOf(A5, D6, FS6, A6).withIndex()) chip(2.18f + 0.075f * i, f, 0.095f, if (i == 3) 0.34f else 0.09f); hum(2.22f, 0.24f, 660f, 940f, 0.17f, 'i') }
            Act.Pc -> { for (i in 0 until 3) tap(0.55f + 0.2333f * (i + 0.5f), 520f, 0.34f); bell(1.34f, D5, 0.16f, 3.4f); bell(1.44f, A5, 0.17f, 3.2f); bell(1.54f, FS5, 0.12f, 3.2f); hum(1.38f, 0.16f, 600f, 820f, 0.16f, 'o'); hum(1.86f, 0.13f, 1020f, 1180f, 0.09f, 'i') }
            Act.Search -> { hum(0.40f, 0.26f, 520f, 480f, 0.14f, 'm'); for (i in 0 until 4) { wood(0.50f + 0.60f * i, listOf(D5, E5, FS5, A5)[i], 0.16f); drop(0.80f + 0.60f * i, 620f + 60f * i, 0.07f) }; hum(2.00f, 0.22f, 500f, 690f, 0.15f, 'm') }
            Act.Read -> { paper(0.20f, 0.26f); for (i in 0 until 5) hum(0.66f + 0.29f * i, 0.17f, 430f + 24f * (i * 2 % 5), 420f + 24f * (i * 3 % 5), 0.08f, 'm'); paper(1.36f, 0.20f); hum(2.32f, 0.22f, 560f, 640f, 0.12f, 'm') }
            Act.Pause -> { air(0.02f, 0.13f, 900f, 2200f, 0.09f); wood(0.14f, A4, 0.34f); wood(0.14f, D5, 0.28f); tap(0.14f, 210f, 0.34f); hum(1.36f, 0.14f, 520f, 480f, 0.10f, 'm') }
            Act.Play -> { slide(0.03f, 0.16f, 520f, 380f, 0.08f); wood(0.22f, D5, 0.30f); wood(0.30f, A5, 0.34f); air(0.20f, 0.36f, 800f, 2600f, 0.11f); hum(0.22f, 0.22f, 640f, 860f, 0.16f, 'i') }
            Act.Skip -> { for (i in 0 until 6) wood(0.20f + 0.157f * i, listOf(D5, E5, FS5, A5, B5, D6)[i], 0.20f); for (i in 0 until 6) tap(0.20f + 0.157f * i, 340f, 0.10f); air(0.18f, 0.80f, 1200f, 2600f, 0.09f) }
            Act.Back -> { for (i in 0 until 6) { wood(0.20f + 0.152f * i, listOf(D6, B5, A5, FS5, E5, D5)[i], 0.20f); air(0.20f + 0.152f * i, 0.13f, 1800f, 1000f, 0.07f) }; slide(1.02f, 0.30f, 420f, 980f, 0.09f); tap(1.36f, 260f, 0.20f) }

            Act.Sun -> { for ((i, f) in listOf(D5, A5, FS5, D6, A6).withIndex()) bell(0.20f + 0.15f * i, f, 0.13f, 2.4f); tick(1.26f, 1900f, 0.22f); tick(1.31f, 1300f, 0.16f); hum(1.56f, 0.34f, 560f, 620f, 0.15f, 'm', 0.5f) }
            // drops on a small umbrella
            Act.Rain -> { tap(0.26f, 300f, 0.20f); air(0.20f, 0.20f, 800f, 1800f, 0.13f); air(0.35f, 3.3f, 3400f, 3000f, 0.045f); for (i in 0 until 26) { val at = 0.42f + i * 0.115f + dice() * 0.07f; drop(at, listOf(D5, FS5, A5, B5, D6)[(dice() * 4.99f).toInt()] * 0.98f, (0.05f + 0.10f * dice()) * (1f - i / 34f), 0.05f) }; hum(2.95f, 0.26f, 600f, 660f, 0.11f, 'm') }
            Act.Snow -> { air(0.0f, 3.2f, 1600f, 1300f, 0.030f); for (i in 0 until 9) bell(0.25f + 0.31f * i + 0.10f * dice(), listOf(A6, FS6, D6, E6, B5)[(dice() * 4.99f).toInt()], 0.050f + 0.03f * dice(), 4.5f); hum(0.80f, 0.20f, 620f, 780f, 0.11f, 'a') }
            Act.Cloud -> { air(0.05f, 1.4f, 700f, 950f, 0.075f); bell(0.30f, A4, 0.11f, 1.8f); bell(0.80f, E5, 0.09f, 1.8f); tap(1.50f, 180f, 0.20f); hum(1.62f, 0.16f, 520f, 760f, 0.13f, 'u'); air(2.20f, 0.26f, 900f, 1700f, 0.06f); air(2.50f, 0.50f, 1900f, 700f, 0.17f); for (i in 0 until 4) hum(3.24f + 0.20f * i, 0.11f, 860f - 40f * i, 740f - 40f * i, 0.15f - 0.02f * i, if (i % 2 == 0) 'i' else 'a') }
            Act.Wind -> { gust(0.0f, 3.4f, 0.15f); hum(0.50f, 0.50f, 560f, 620f, 0.11f, 'u', 1.5f); hum(1.70f, 0.40f, 600f, 540f, 0.09f, 'u', 1.5f) }
            // one flash, far away, and a very small somebody
            Act.Storm -> { air(0f, 1.2f, 500f, 400f, 0.06f); tick(1.23f, 3200f, 0.30f); air(1.22f, 0.16f, 5000f, 1800f, 0.16f); hum(1.38f, 0.18f, 900f, 1180f, 0.18f, 'i'); thunder(1.55f, 1.9f, 0.34f); hum(2.10f, 0.34f, 480f, 430f, 0.09f, 'u', 2f) }
            Act.Hot -> { slide(0.10f, 0.80f, 620f, 300f, 0.06f); hum(0.30f, 0.40f, 520f, 380f, 0.13f, 'a', 0.5f); paper(0.52f, 0.20f); for (i in 0 until 4) air(0.74f + 0.714f * i, 0.42f, 600f, 1500f, 0.10f); hum(2.66f, 0.62f, 560f, 340f, 0.15f, 'a', 0.5f) }
            Act.Cold -> { for (i in 0 until 22) tick(0.34f + 0.074f * i, 1250f + 160f * (i % 2), 0.11f * (1f - 0.3f * abs(sin(i * 0.5f)))); hum(0.40f, 0.60f, 640f, 600f, 0.12f, 'u', 3.2f); hum(2.06f, 0.36f, 560f, 620f, 0.13f, 'm') }
            Act.Night -> { hum(0.24f, 0.66f, 620f, 330f, 0.17f, 'a', 0.3f); tap(1.06f, 260f, 0.14f); for ((i, f) in listOf(A5, FS5, D5, A4).withIndex()) bell(1.20f + 0.42f * i, f, 0.12f - 0.012f * i, 2f); snore(2.55f, 0.09f) }
            Act.Morning -> { hum(0.34f, 0.84f, 360f, 660f, 0.16f, 'a', 0.3f); for ((i, f) in listOf(D5, E5, A5, B5, D6).withIndex()) bell(1.34f + 0.13f * i, f, 0.15f, 2.2f); hum(1.52f, 0.24f, 620f, 900f, 0.17f, 'a'); chirp(2.20f, 0.08f); chirp(2.52f, 0.06f) }

            Act.Coin -> { bell(0.15f, E6, 0.22f, 5f); bell(0.155f, B5, 0.12f, 5f); for (i in 0 until 9) tick(0.20f + 0.095f * i, 2600f, 0.07f * (1f - 0.5f * sin(PI.toFloat() * i / 8f))); bell(1.07f, D6, 0.22f, 6f); tap(1.07f, 330f, 0.28f); hum(1.26f, 0.18f, 600f, 780f, 0.14f, 'i') }
            Act.Dice -> { slide(0.06f, 0.20f, 360f, 620f, 0.07f); tap(0.34f, 420f, 0.28f); tap(0.56f, 360f, 0.38f); tap(0.70f, 400f, 0.24f); tap(0.80f, 380f, 0.16f); wood(0.86f, D5, 0.26f); wood(0.96f, A5, 0.26f); drop(1.28f, 620f, 0.16f); drop(1.36f, 780f, 0.16f); hum(2.06f, 0.22f, 640f, 860f, 0.16f, 'a') }
            Act.Hello -> { slide(0.08f, 0.14f, 420f, 760f, 0.08f); hum(0.18f, 0.15f, 620f, 680f, 0.19f, 'a'); hum(0.38f, 0.30f, 880f, 700f, 0.20f, 'o', 0.5f); wood(0.18f, D5, 0.20f); wood(0.38f, A5, 0.20f) }
            Act.Me -> { slide(0.06f, 0.20f, 380f, 720f, 0.08f); for ((i, f) in listOf(D5, A5, D6).withIndex()) { wood(0.28f + 0.10f * i, f, 0.24f); bell(0.28f + 0.10f * i, f, 0.12f, 3f) }; hum(0.66f, 0.26f, 660f, 900f, 0.18f, 'a', 0.6f); slide(1.12f, 0.24f, 680f, 360f, 0.07f); tap(1.34f, 180f, 0.14f); drop(1.88f, 760f, 0.11f) }
            Act.Bye -> { hum(0.14f, 0.20f, 800f, 700f, 0.18f, 'a'); hum(0.42f, 0.38f, 660f, 520f, 0.18f, 'a', 0.5f); wood(0.14f, A5, 0.18f); wood(0.42f, D5, 0.20f); hum(1.72f, 0.16f, 760f, 640f, 0.10f, 'i'); drop(1.74f, 820f, 0.08f) }
            Act.Thanks -> { slide(0.14f, 0.26f, 620f, 360f, 0.07f); hum(0.30f, 0.32f, 480f, 430f, 0.14f, 'm'); slide(0.86f, 0.24f, 380f, 760f, 0.07f); bell(0.98f, FS5, 0.15f, 2.6f); bell(1.08f, A5, 0.15f, 2.6f); bell(1.18f, D6, 0.13f, 2.6f) }
            Act.Shy -> { hum(0.16f, 0.14f, 620f, 740f, 0.15f, 'i'); hum(0.36f, 0.14f, 680f, 800f, 0.15f, 'i'); hum(0.56f, 0.40f, 760f, 540f, 0.15f, 'm', 0.9f); drop(0.98f, 820f, 0.10f); drop(1.55f, 940f, 0.08f) }
            Act.Laugh -> { for (i in 0 until 6) hum(0.15f + 0.2992f * i, 0.13f, (760f + 60f * sin(i * 1.9f)) * (1f - 0.03f * i), (640f + 60f * sin(i * 1.9f)) * (1f - 0.03f * i), 0.19f - 0.015f * i, if (i % 2 == 0) 'i' else 'a') }
            Act.Party -> { air(0.06f, 0.14f, 1500f, 4200f, 0.20f); pop(0.12f, 0.42f, 420f); chipHorn(0.30f, 0.40f, 0.10f); for (i in 0 until 14) bell(0.34f + 0.12f * i, listOf(D6, FS6, A5, A6, E6, B5)[(i * 5) % 6], 0.060f, 6f); for ((i, f) in listOf(D5, FS5, A5, D6).withIndex()) wood(0.60f + 0.145f * i, f, 0.26f); hum(0.70f, 0.50f, 720f, 1000f, 0.19f, 'a', 0.6f); hum(1.55f, 0.34f, 900f, 1060f, 0.14f, 'i') }
            // two bars of a small tune of its own
            Act.Dance -> { val n = BuddyMoves.BEAT; val tune = listOf(D5, FS5, A5, FS5, B5, A5, FS5, E5, D5, FS5, A5, D6, B5, A5, E5, D5); val bass = listOf(D4, A4, B4 / 2, FS4, D4, A4, 392f / 2, A4 / 2)
                for (i in 0 until 16) { if (i % 2 == 0 || i % 4 == 3) wood(n * i, tune[i], 0.26f); wood(n * (i + 0.5f), tune[i] * if (i % 3 == 0) 1.5f else 1f, 0.13f); tap(n * i, if (i % 2 == 0) 120f else 260f, if (i % 2 == 0) 0.26f else 0.15f); tick(n * (i + 0.5f), 3000f, 0.05f) }
                for (i in 0 until 8) bass(n * 2 * i, bass[i] / 2, 0.24f); for (i in intArrayOf(3, 11)) hum(n * i, 0.22f, 700f, 880f, 0.13f, 'a'); slide(n * 7f, 0.40f, 500f, 1300f, 0.08f); slide(n * 15f, 0.36f, 500f, 1300f, 0.08f) }
            Act.Yawn -> { hum(0.26f, 0.95f, 660f, 320f, 0.17f, 'a', 0.25f); air(0.20f, 0.60f, 700f, 1400f, 0.05f); tap(1.36f, 170f, 0.10f); hum(1.66f, 0.16f, 420f, 460f, 0.10f, 'm') }
        }
    }

    private fun Band.journey(t: TripKind) = when (t) {
        TripKind.Film -> { slide(0.02f, 0.12f, 420f, 600f, 0.08f); air(0.12f, 0.62f, 500f, 2400f, 0.20f); hum(0.16f, 0.34f, 480f, 620f, 0.12f, 'u'); tap(0.66f, 110f, 0.34f); for ((i, f) in listOf(D4, A4, D5, FS5, A5).withIndex()) bell(0.74f + 0.035f * i, f, 0.14f, 2f); hum(0.84f, 0.26f, 700f, 920f, 0.15f, 'a') }
        TripKind.Game -> { air(0.03f, 0.20f, 700f, 2000f, 0.12f); hum(0.26f, 0.20f, 380f, 440f, 0.17f, 'u', 1.2f); air(0.26f, 0.24f, 400f, 1100f, 0.16f); hum(0.58f, 0.40f, 400f, 560f, 0.19f, 'u', 1.4f); air(0.58f, 0.52f, 420f, 2200f, 0.22f); tap(1.14f, 95f, 0.46f); for ((i, f) in listOf(A5, D6, FS6).withIndex()) chip(1.20f + 0.07f * i, f, 0.07f, if (i == 2) 0.24f else 0.09f); hum(1.34f, 0.28f, 640f, 440f, 0.13f, 'a', 0.4f) }
        TripKind.App -> { drop(0.06f, 420f, 0.26f); hum(0.14f, 0.20f, 600f, 900f, 0.14f, 'i'); air(0.24f, 0.46f, 500f, 3000f, 0.17f); drop(0.30f, 300f, 0.34f, 0.20f); bell(0.60f, D5, 0.13f, 2.4f); bell(0.64f, A5, 0.13f, 2.4f) }
    }

    /** The instruments. Times are in the act's own seconds. */
    private class Band(private val tempo: Float, private val pitch: Float) {
        private var x = FloatArray(RATE * 2)
        var end = 0f; private set
        private var seed = 20_270_101
        fun dice(): Float { seed = seed * 1_103_515_245 + 12_345; return ((seed ushr 16) and 0x7fff) / 32767f }
        private fun noise() = dice() * 2f - 1f

        private inline fun on(at: Float, dur: Float, f: (i: Int, t: Float) -> Float) {
            val from = (at / tempo * RATE).toInt(); val n = (dur * RATE).toInt(); if (from + n > x.size) x = x.copyOf(from + n + RATE)
            end = max(end, at / tempo + dur)
            for (i in 0 until n) x[from + i] += f(i, i / RATE.toFloat())
        }
        /** A tone whose height moves: its phase is summed, so it never clicks. */
        private class Turn { var p = 0.0; fun by(hz: Float): Float { p += 2 * PI * hz / RATE; return p.toFloat() } }

        /** A drop of water: it rises as it closes. */
        fun drop(at: Float, hz: Float, v: Float, long: Float = 0.09f) { val w = Turn(); on(at, long * 2.4f) { _, t -> val p = w.by(hz * (1f + 1.1f * (1f - exp(-t / long * 1.3f)))); v * (t / 0.003f).coerceAtMost(1f) * exp(-t / long * 2.2f) * (sin(p) + 0.12f * sin(2 * p)) * fall(t, long * 2.4f) } }
        fun bell(at: Float, hz: Float, v: Float, d: Float) = on(at, min(2.2f, 5.2f / d)) { _, t -> val w = 2 * PI.toFloat() * hz * t; v * (t / 0.0025f).coerceAtMost(1f) * (exp(-t * d) * sin(w) + 0.34f * exp(-t * d * 1.8f) * sin(2.005f * w) + 0.16f * exp(-t * d * 3.2f) * sin(3.01f * w) + 0.05f * exp(-t * d * 6f) * sin(5.4f * w)) * fall(t, min(2.2f, 5.2f / d)) }
        fun wood(at: Float, hz: Float, v: Float) = on(at, 0.55f) { _, t -> val w = 2 * PI.toFloat() * hz * t; v * (t / 0.002f).coerceAtMost(1f) * (exp(-t * 9f) * sin(w) + 0.22f * exp(-t * 26f) * sin(3.93f * w) + 0.07f * exp(-t * 60f) * sin(9.2f * w)) * fall(t, 0.55f) }
        fun bass(at: Float, hz: Float, v: Float) = on(at, 0.7f) { _, t -> val w = 2 * PI.toFloat() * hz * t; v * (t / 0.006f).coerceAtMost(1f) * exp(-t * 4.5f) * (sin(w) + 0.30f * sin(2 * w) + 0.10f * sin(3 * w)) * fall(t, 0.7f) }
        fun slide(at: Float, long: Float, a: Float, b: Float, v: Float) { val w = Turn(); val d = long / tempo; on(at, d) { _, t -> val u = t / d; val p = w.by(a * (b / a).pow(u * u * (3 - 2 * u))); v * sin(PI.toFloat() * u.pow(0.7f)).coerceAtLeast(0f) * (sin(p) + 0.18f * sin(2 * p)) } }
        fun tap(at: Float, hz: Float, v: Float) { val w = Turn(); var l = 0f; on(at, 0.16f) { _, t -> val p = w.by(hz * (1f + 0.7f * exp(-t * 60f))); l += 0.22f * (noise() - l); v * ((t / 0.0015f).coerceAtMost(1f) * exp(-t * 34f) * sin(p) + 0.9f * exp(-t * 190f) * l) } }
        fun tick(at: Float, hz: Float, v: Float) = on(at, 0.05f) { _, t -> val w = 2 * PI.toFloat() * hz * t; v * (t / 0.0008f).coerceAtMost(1f) * exp(-t * 130f) * (sin(w) + 0.5f * sin(2.7f * w)) }
        fun pop(at: Float, v: Float, hz: Float) { val w = Turn(); on(at, 0.10f) { _, t -> v * (t / 0.001f).coerceAtMost(1f) * exp(-t * 48f) * sin(w.by(hz * (1f + 1.6f * t / 0.05f))) + v * 0.5f * exp(-t * 320f) * noise() } }
        fun clap(at: Float, v: Float) { val f = Band2(); on(at, 0.09f) { _, t -> v * exp(-t * 60f) * (t / 0.001f).coerceAtMost(1f) * f.pass(noise(), 1300f, 0.5f) * 1.6f } }
        /** A plain square tone of an old game, rounded off. */
        fun chip(at: Float, hz: Float, v: Float, long: Float = 0.11f) = on(at, long) { _, t -> val w = 2 * PI.toFloat() * hz * t; v * (t / 0.003f).coerceAtMost(1f) * (1f - t / long).pow(0.7f) * tanh(2.2f * sin(w)) }
        fun chipHorn(at: Float, long: Float, v: Float) { val w = Turn(); on(at, long) { _, t -> val u = t / long; val p = w.by(520f * (1f + 0.35f * sin(PI.toFloat() * u)) * (1f + 0.03f * sin(t * 190f))); v * sin(PI.toFloat() * u).coerceAtLeast(0f).pow(0.5f) * tanh(1.6f * sin(p) + 0.6f * sin(2 * p)) } }
        fun air(at: Float, long: Float, a: Float, b: Float, v: Float) { val d = long / tempo; val f = Band2(); on(at, d) { _, t -> val u = t / d; v * 2.1f * sin(PI.toFloat() * u).coerceAtLeast(0f).pow(1.5f) * f.pass(noise(), a * (b / a).pow(u), 0.9f) } }
        fun gust(at: Float, long: Float, v: Float) { val f = Band2(); val g = Band2(); on(at, long) { _, t -> val u = t / long; val k = 0.5f + 0.3f * sin(t * 2.9f) + 0.2f * sin(t * 6.1f + 1f); val n = noise(); v * 2.2f * sin(PI.toFloat() * u).coerceAtLeast(0f).pow(0.6f) * (f.pass(n, 420f + 520f * k, 0.25f) * (0.4f + 0.6f * k) + 0.4f * g.pass(n, 1100f + 900f * k, 0.12f) * k) } }
        fun paper(at: Float, v: Float) { val f = Band2(); on(at, 0.17f) { i, t -> val g = 0.45f + 0.55f * abs(sin(t * 150f + 3f * sin(t * 47f))); v * 1.5f * sin(PI.toFloat() * (t / 0.17f)).coerceAtLeast(0f) * g * f.pass(noise(), 3000f + 1200f * sin(t * 60f), 0.7f) } }
        fun crunch(at: Float, v: Float) { val f = Band2(); on(at, 0.055f) { _, t -> v * 1.7f * exp(-t * 62f) * (0.4f + 0.6f * abs(sin(t * 900f))) * f.pass(noise(), 1900f, 0.6f) } }
        fun thunder(at: Float, long: Float, v: Float) { var a = 0f; var b = 0f; on(at, long) { _, t -> a += 0.018f * (noise() - a); b += 0.030f * (a - b); val k = (t / 0.10f).coerceAtMost(1f) * exp(-t * 2.1f) * (0.65f + 0.35f * sin(t * 9f + 1.5f * sin(t * 4f))); v * 16f * b * k * fall(t, long) } }
        fun snore(at: Float, v: Float) { hum(at, 0.60f, 250f, 300f, v, 'm', 0.4f); air(at + 0.85f, 0.60f, 1500f, 900f, v * 0.55f) }
        fun chirp(at: Float, v: Float) { for (i in 0 until 3) { val w = Turn(); on(at + 0.075f * i, 0.055f) { _, t -> v * sin(PI.toFloat() * t / 0.055f).coerceAtLeast(0f) * sin(w.by(3100f + 900f * sin(t * 90f))) } } }

        /**
         * Its own voice: a small throat (a soft buzz) behind a mouth that says one vowel. It says no
         * words, only what it feels: [a] to [b] is the whole of the sentence.
         */
        fun hum(at: Float, long: Float, a: Float, b: Float, v: Float, mouth: Char, shake: Float = 0.35f) {
            val (f1, f2, w2) = when (mouth) { 'a' -> Triple(1050f, 1750f, 0.55f); 'i' -> Triple(520f, 3000f, 0.34f); 'o' -> Triple(700f, 1150f, 0.5f); 'u' -> Triple(480f, 980f, 0.28f); else -> Triple(380f, 1300f, 0.10f) }
            val d = long / tempo; val w = Turn(); var breath = 0f
            on(at, d) { _, t ->
                val u = t / d; val glide = u * u * (3 - 2 * u)
                // (every sound begins a little under where it is going, as a small voice does)
                val hz = pitch * a * (b / a).pow(glide) * (1f - 0.10f * exp(-t * 38f)) * (1f + 0.016f * shake * sin(t * 42f) * min(1f, t * 8f))
                val p = w.by(hz); var s = 0f
                for (h in 1..7) { val f = h * hz; if (f > 7000f) break; val k = exp(-((f - f1 * 1.15f) / 520f).pow(2)) + w2 * exp(-((f - f2 * 1.15f) / 620f).pow(2)) + (if (h == 1) 0.55f else 0.035f); s += k / h.toFloat().pow(0.55f) * sin(h * p) }
                breath += 0.35f * (noise() - breath)
                v * 0.92f * (t / 0.018f).coerceAtMost(1f) * ((d - t) / (0.30f * d).coerceIn(0.03f, 0.12f)).coerceIn(0f, 1f).pow(1.3f) * (0.82f + 0.18f * sin(PI.toFloat() * u)) * (s + 0.05f * breath)
            }
        }

        private fun fall(t: Float, d: Float) = ((d - t) / 0.03f).coerceIn(0f, 1f)

        /** A filter that lets one band of it through. */
        private class Band2 { private var lo = 0f; private var mid = 0f; fun pass(n: Float, hz: Float, q: Float): Float { val f = 2f * sin(PI.toFloat() * hz / RATE); lo += f * mid; val hi = n - lo - q * mid; mid += f * hi; return mid * q } }

        /** The small room it all happens in, its top taken off, and never over full. */
        fun finish(): FloatArray {
            val n = ((end + 0.45f) * RATE).toInt(); val y = x.copyOf(n); val wet = FloatArray(n)
            for ((d, g) in listOf(1237 to 0.70f, 1453 to 0.68f, 1693 to 0.66f, 1951 to 0.64f)) { val c = FloatArray(d); var i = 0; var low = 0f; for (k in 0 until n) { val o = c[i]; low += 0.42f * (o - low); c[i] = y[k] + g * low; i = if (i + 1 == d) 0 else i + 1; wet[k] += o * 0.25f } }
            for (d in intArrayOf(347, 113)) { val c = FloatArray(d); var i = 0; for (k in 0 until n) { val o = c[i]; val v = wet[k] + 0.6f * o; c[i] = v; wet[k] = o - 0.6f * v; i = if (i + 1 == d) 0 else i + 1 } }
            var l = 0f; val last = (0.25f * RATE).toInt()
            for (k in 0 until n) { l += 0.62f * (y[k] + 0.26f * wet[k] - l); y[k] = tanh(1.15f * l) * 0.87f * if (n - k < last) (n - k) / last.toFloat() else 1f }
            // (all of them about as loud as one another, the large ones still a little more)
            var loud = 1e-5f; var k = 0
            while (k + 4410 <= n) { var e = 0f; for (j in k until k + 4410) e += y[j] * y[j]; loud = max(loud, e / 4410); k += 2205 }
            val g = (LEVEL / kotlin.math.sqrt(loud)).pow(0.7f); for (j in 0 until n) y[j] = (y[j] * g).coerceIn(-0.95f, 0.95f)
            return y
        }
    }
    /** How loud the loudest tenth of a second of one is to be. */
    private const val LEVEL = 0.15f
}
