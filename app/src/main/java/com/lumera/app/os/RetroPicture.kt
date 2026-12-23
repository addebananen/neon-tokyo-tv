package com.lumera.app.os

/**
 * Neon Tokyo OS: the picture a classic game is drawn with (plain Kotlin, no Android: the box
 * writes these files as root beside its RetroArch settings before the game starts).
 *
 * Sharp is the game's own pixels, as the OS draws them by default. Screen lines lays the lines
 * of an old TV over them (each line a soft beam, the bright ones wider, the dark gap between),
 * and Handheld grid draws each pixel as a cell of a handheld's screen with its thin gap. Both
 * are the OS's own shaders, in RetroArch's GLSL (the box's RetroArch draws with GL): drawn at
 * six times the game's size, then smoothed up to the TV, so the box's small GPU never shades 4K
 * every frame. RetroArch finds them as its "global" preset beside the settings file it was
 * started with (video_shader_parse.c, video_shader_load_auto_shader_preset); a preset saved in
 * RetroArch's own menu still comes first.
 */
object RetroPicture {
    enum class Look(val key: String, val words: String, val note: String) {
        Sharp("sharp", "Sharp", "The game's own pixels, sharp to the edge"),
        Lines("lines", "Screen lines", "The lines of an old TV over the picture, as it was first seen"),
        Grid("grid", "Handheld grid", "Each pixel a cell of a handheld's screen");

        /** The next look, as OK steps through them. */
        fun next(): Look = entries[(ordinal + 1) % entries.size]
    }

    fun of(key: String?): Look = Look.entries.firstOrNull { it.key == key } ?: Look.Sharp

    /**
     * The consoles a look is offered for: the 2D ones, a few hundred lines high, which the box
     * shades at six times their size with ease (a SNES's 256x224 is 1536x1344). A 3D console's
     * picture is already bigger (an N64 drawn at 640x480, a PlayStation's 640x480 modes), and six
     * times that is more than the box's GPU draws each frame (function critic 8): those stay Sharp.
     */
    fun offered(console: String?): Boolean = console in TWO_D

    private val TWO_D = setOf(
        "NES", "Famicom Disk", "SNES", "Game Boy", "GB Color", "GBA", "Mega Drive", "Master System",
        "Game Gear", "PC Engine", "Atari 2600", "Atari 7800", "Neo Geo Pocket", "Virtual Boy",
        "WonderSwan", "WonderSwan Color", "Arcade", "Neo Geo", "Mega-CD", "32X", "DS"
    )

    /** The preset RetroArch loads: the look's pass at six times the game's size, then smoothed to the screen. */
    fun preset(look: Look): String = buildString {
        appendLine("shaders = \"2\"")
        appendLine("shader0 = \"shaders/neon-${look.key}.glsl\"")
        appendLine("filter_linear0 = \"false\"")
        appendLine("scale_type0 = \"source\"")
        appendLine("scale0 = \"6.000000\"")
        appendLine("shader1 = \"shaders/neon-pass.glsl\"")
        appendLine("filter_linear1 = \"true\"")
        appendLine("scale_type1 = \"viewport\"")
        appendLine("scale1 = \"1.000000\"")
    }

    /**
     * Root's lines that put [look] in place in RetroArch's folder [dir] (the one its settings file
     * is in): the preset and its shaders for a look, none for Sharp. Owners and labels are set by
     * the script they are part of.
     */
    fun script(dir: String, look: Look): String = buildString {
        val d = quote(dir)
        if (look == Look.Sharp) {
            append("rm -f $d/global.glslp; ")
            return@buildString
        }
        append("mkdir -p $d/shaders; ")
        fun put(path: String, text: String) {
            val b64 = java.util.Base64.getEncoder().encodeToString(text.toByteArray())
            append("echo '$b64' | base64 -d > $d/$path; ")
        }
        put("shaders/neon-${look.key}.glsl", shader(look))
        put("shaders/neon-pass.glsl", PASS)
        put("global.glslp", preset(look))
    }

    /** The look's own pass. */
    fun shader(look: Look): String = when (look) {
        Look.Sharp -> PASS
        Look.Lines -> HEAD + LINES
        Look.Grid -> HEAD + GRID
    }

    // RetroArch's GLSL: one file, its vertex part and its fragment part, for desktop GL and GLES
    private const val VERTEX = """#if defined(VERTEX)
#if __VERSION__ >= 130
#define COMPAT_VARYING out
#define COMPAT_ATTRIBUTE in
#else
#define COMPAT_VARYING varying
#define COMPAT_ATTRIBUTE attribute
#endif
#ifdef GL_ES
#define COMPAT_PRECISION mediump
#else
#define COMPAT_PRECISION
#endif
COMPAT_ATTRIBUTE vec4 VertexCoord;
COMPAT_ATTRIBUTE vec4 TexCoord;
COMPAT_VARYING vec4 TEX0;
uniform mat4 MVPMatrix;
void main()
{
    gl_Position = MVPMatrix * VertexCoord;
    TEX0.xy = TexCoord.xy;
}
#elif defined(FRAGMENT)
#if __VERSION__ >= 130
#define COMPAT_VARYING in
#define COMPAT_TEXTURE texture
out vec4 FragColor;
#else
#define COMPAT_VARYING varying
#define FragColor gl_FragColor
#define COMPAT_TEXTURE texture2D
#endif
#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#define COMPAT_PRECISION mediump
#else
#define COMPAT_PRECISION
#endif
uniform COMPAT_PRECISION vec2 TextureSize;
uniform COMPAT_PRECISION vec2 InputSize;
uniform COMPAT_PRECISION vec2 OutputSize;
uniform sampler2D Texture;
COMPAT_VARYING vec4 TEX0;
"""

    private const val HEAD = "// Neon Tokyo OS\n$VERTEX"

    /** Draws the pass before it, smoothed by RetroArch's own filtering, as it is. */
    private const val PASS = "// Neon Tokyo OS: the picture as it is\n" + VERTEX + """void main()
{
    FragColor = vec4(COMPAT_TEXTURE(Texture, TEX0.xy).rgb, 1.0);
}
#endif
"""

    /** An old TV's lines: each line of the game a beam, wider where it is bright, a dark gap between. */
    private const val LINES = """void main()
{
    vec2 p = TEX0.xy * TextureSize;
    vec2 i = floor(p);
    vec2 f = p - i;
    vec2 uv = (i + 0.5) / TextureSize;
    vec3 c = COMPAT_TEXTURE(Texture, uv).rgb;
    // (sharp across the line, the next pixel blended in at the very edge: no hard stair)
    vec3 n = COMPAT_TEXTURE(Texture, uv + vec2(1.0 / TextureSize.x, 0.0)).rgb;
    c = mix(c, n, smoothstep(0.8, 1.0, f.x) * 0.5);
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    float w = mix(0.2, 0.32, l);
    float d = f.y - 0.5;
    // (the gap between lines dimmed, never black: the picture keeps its light)
    float beam = 0.42 + 0.58 * exp(-(d * d) / (2.0 * w * w));
    FragColor = vec4(min(c * beam * 1.18, vec3(1.0)), 1.0);
}
#endif
"""

    /** A handheld's screen: each pixel a cell, a thin gap round it. */
    private const val GRID = """void main()
{
    vec2 p = TEX0.xy * TextureSize;
    vec2 i = floor(p);
    vec2 f = p - i;
    vec3 c = COMPAT_TEXTURE(Texture, (i + 0.5) / TextureSize).rgb;
    vec2 e = smoothstep(vec2(0.0), vec2(0.16), f) * smoothstep(vec2(0.0), vec2(0.16), vec2(1.0) - f);
    float cell = mix(0.7, 1.0, e.x * e.y);
    FragColor = vec4(min(c * cell * 1.1, vec3(1.0)), 1.0);
}
#endif
"""

    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
