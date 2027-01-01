package com.lumera.app.os

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every app-wide object that holds Compose state is made as the process starts ([OsStates]): one
 * that a worker touches first while a screen is being composed ends the process Home lives in.
 */
class OsStatesTest {
    /** Only ever touched on the main thread, and not light to make. */
    private val mainOnly = setOf("JamPanel", "DojoNav", "OtherPlayer", "PlaneClaim", "OsWishFocus")

    @Test fun everyObjectWithStateIsMadeAtTheStart() {
        val root = listOf("src/main/java/com/lumera/app", "app/src/main/java/com/lumera/app").map(::File).first { it.isDirectory }
        val made = (File(root, "os/OsStates.kt").readText() + File(root, "os/OsGames.kt").readText().substringAfter("fun states()").substringBefore("\n    }"))
            .let { Regex("\\b[A-Z]\\w+").findAll(it).map { m -> m.value }.toSet() }
        val open = Regex("^(\\s*)(?:(?:internal|private|data|public) )*object (\\w+).*\\{\\s*$")
        val state = Regex("(?:mutable\\w*StateOf|mutableState(?:List|Map)Of)")
        val missing = ArrayList<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val lines = f.readLines()
            lines.forEachIndexed { i, l ->
                val m = open.find(l) ?: return@forEachIndexed
                val (indent, name) = m.destructured
                val own = Regex("^$indent {4}(?:@\\w+ )?(?:(?:private|internal|override) )*va[lr] ")
                val has = lines.drop(i + 1).takeWhile { !it.startsWith("$indent}") }.any { own.containsMatchIn(it) && state.containsMatchIn(it) && "by lazy" !in it }
                if (has && name !in made && name !in mainOnly) missing += "$name (${f.name})"
            }
        }
        assertEquals("add these to OsStates.make()", emptyList<String>(), missing)
    }
}
