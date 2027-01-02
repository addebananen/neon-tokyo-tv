package com.lumera.app.assist

/** What the ears and the mouth tell the one who asked, always on the main thread. */
interface VoiceHears {
    /** How loud it is right now, 0..1. */
    fun level(x: Float)
    /** What it has made out so far, while one still speaks. */
    fun partial(text: String)
    /** One has stopped: the readings, best first, and what was heard with nothing to lean on. Empty: nobody said anything. */
    fun heard(readings: List<Pair<String, Float>>, free: String?)
    /** How the lips go ([Lips]) in what is heard from [from] seconds into the answer on. */
    fun lips(from: Float, way: ByteArray)
    /** The answer began to be heard at [zero] (System.nanoTime). */
    fun clock(zero: Long)
    /** The sentence it was asked to say has been said. */
    fun spoke()
    /** [why]: for the log and the settings page; the one who asked is told that it did not work. */
    fun failed(why: VoiceTrouble)
}

enum class VoiceTrouble { NoMicrophone, NotAllowed, Engine }

/** The ears and the mouth, in a process of their own. The Google TV app has none. */
internal interface VoiceEngine {
    /** Gets ready, so the first word is not waited for. */
    fun warm()
    /** Listens; [hold]: until [stop], else until one goes quiet. */
    fun listen(hold: Boolean)
    /** It was only tapped: from here on it ends when one goes quiet. */
    fun tapped()
    /** The button was let go: what was said is read. */
    fun stop()
    /** Forget it: nothing more comes. */
    fun cancel()
    fun say(text: String, swedish: Boolean, voice: AssistVoice)
    /** The names to listen for changed. */
    fun names(all: Map<String, List<String>>)
    /** The memory is needed elsewhere (a game starts): gone until it is asked for again. */
    fun rest()
}
