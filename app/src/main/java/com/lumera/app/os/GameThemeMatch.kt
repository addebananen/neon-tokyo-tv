package com.lumera.app.os

import java.text.Normalizer

/**
 * Neon Tokyo OS: which of the songs and videos a search answers with is a game's own main theme.
 * Nothing is played on a guess: the game's whole name must be there, no other game's (its sequel's,
 * or a longer name that begins the same), a word that says it is the theme (or the name of the
 * theme itself, for the games whose theme has one, [KNOWN]), and nothing that says it is someone
 * else's take on it (a cover, a remix, a piano version). None that holds: no music, said so.
 *
 * Plain rules on plain words, so they are tested on the JVM (GameThemeMatchTest).
 */
internal object GameThemeMatch {
    /** One answer of a search. */
    class Hit(val id: String, val title: String, val by: String, val line: String, val ms: Long, /** a song of YouTube Music's, not a video */ val song: Boolean)

    class Picked(val hit: Hit, val score: Float, /** its likeliest name, or plainly the main theme: no need to ask further */ val first: Boolean = true)

    /** Fewest points for a hit to be played without being asked. */
    const val SURE = 5f

    /** Words two spellings of one name differ by. (Before [KNOWN], whose names go through it.) */
    private val SMALL = setOf("the", "a", "an", "s", "tm", "to", "of")

    /**
     * What the main theme of a well-known game is called, where it is not just "main theme": the
     * names only, the first the likeliest; after an @, who made it, where the soundtrack is out on
     * YouTube Music under their name. Keyed by the game's name as [keyOf] writes it.
     */
    private const val TABLE = """
        super mario bros=overworld|ground theme|main theme
        super mario bros 2=overworld|main theme
        super mario bros 3=overworld|ground theme|world 1
        super mario land=overworld|birabuto|main theme
        super mario land 2=overworld|athletic|main theme
        super mario world=overworld|title|main theme
        super mario world 2=athletic|flower garden|overworld
        yoshi island=athletic|flower garden|overworld
        super mario 64=main theme|bob omb battlefield|title
        super mario sunshine=delfino plaza|title
        super mario galaxy=gusty garden galaxy|overture|title
        super mario galaxy 2=yoshi star galaxy|starship mario|title
        new super mario bros=overworld|title
        new super mario bros wii=overworld|title
        super mario kart=title|main theme
        mario kart 64=main theme|title
        mario kart double dash=title|main theme
        mario kart wii=main theme|title
        super mario rpg=beware the forest mushrooms|main theme|title
        paper mario=main theme|title
        paper mario thousand year door=main theme|title
        luigi mansion=main theme|title|luigi mansion theme
        legend of zelda=overworld|main theme|title
        zelda 2 adventure of link=temple|palace|title
        zelda link to past=hyrule field|overworld|main theme|title
        legend of zelda link to past=hyrule field|overworld|main theme|title
        legend of zelda link awakening=tal tal heights|title|main theme
        legend of zelda link awakening dx=tal tal heights|title|main theme
        legend of zelda ocarina of time=title|hyrule field
        legend of zelda majora mask=clock town|termina field|title
        legend of zelda wind waker=title|legendary hero|great sea
        legend of zelda twilight princess=hyrule field|title|main theme
        legend of zelda skyward sword=ballad of goddess|main theme|title
        legend of zelda oracle of ages=title|overworld
        legend of zelda oracle of seasons=title|overworld|horon village
        legend of zelda minish cap=title|hyrule field
        metroid=title|brinstar
        super metroid=theme of super metroid|title|main theme|brinstar
        metroid fusion=title|main theme
        metroid prime=title|main theme
        donkey kong country=dk island swing|theme|title|aquatic ambience@david wise
        donkey kong country 2=stickerbush symphony|main theme|title@david wise
        donkey kong country 3=main theme|title|stilt village
        donkey kong 64=dk rap|jungle japes|title
        kirby dream land=green greens|title
        kirby adventure=vegetable valley|title|butter building
        kirby super star=gourmet race|title
        star fox=main theme|title|corneria
        star fox 64=main theme|title|star wolf
        f zero=mute city|big blue|title
        f zero x=mute city|big blue|title
        f zero gx=title|mute city|big blue
        earthbound=eight melodies|onett|title
        pokemon red=title|opening|pallet town
        pokemon blue=title|opening|pallet town
        pokemon yellow=title|opening|pallet town
        pokemon gold=title|opening|new bark town
        pokemon silver=title|opening|new bark town
        pokemon crystal=title|opening|new bark town
        pokemon ruby=title|opening|littleroot town
        pokemon sapphire=title|opening|littleroot town
        pokemon emerald=title|opening|littleroot town
        pokemon firered=title|opening
        pokemon leafgreen=title|opening
        super smash bros=opening|title|main theme|intro
        super smash bros melee=opening|menu|main theme|title
        super smash bros brawl=main theme|title
        animal crossing=main theme|title
        pikmin=title|main theme|forest of hope
        banjo kazooie=main title|main theme|title|spiral mountain
        banjo tooie=main title|main theme|title
        goldeneye 007=main theme|james bond theme|intro|title
        perfect dark=main theme|title|carrington institute
        diddy kong racing=main theme|title
        conker bad fur day=windy|title|main theme
        wii sports=title|main theme
        wii sports resort=title|main theme
        wii play=title|main theme
        tetris=type a|a type|korobeiniki|theme a|main theme
        tetris dx=title|korobeiniki
        dr mario=fever|chill
        punch out=title|main theme|fight theme
        mike tyson punch out=title|main theme|fight theme
        ice climber=title|main theme
        excitebike=title|main theme
        duck hunt=title|main theme
        balloon fight=balloon trip|title
        castlevania=vampire killer
        castlevania 2=bloody tears
        castlevania 3=beginning
        super castlevania 4=simon belmont theme|theme of simon|title
        castlevania symphony of night=dracula castle|lost painting|marble gallery@michiru yamane
        castlevania aria of sorrow=castle corridor|title
        mega man=title|cut man
        mega man 2=title|opening|dr wily stage 1|wily stage 1|wily castle
        mega man 3=title|opening
        mega man x=opening stage|title|intro stage
        contra=jungle|stage 1|title
        contra 3=stage 1|title
        gradius=challenger 1985|stage 1|title
        ninja gaiden=act 1|opening|title
        ducktales=moon|title
        chrono trigger=main theme|chrono trigger|theme of chrono|corridors of time|wind scene@yasunori mitsuda
        chrono cross=scars of time@yasunori mitsuda
        final fantasy=main theme|prelude|opening@nobuo uematsu
        final fantasy 4=theme of love|main theme|prelude@nobuo uematsu
        final fantasy 5=main theme|ahead on our way@nobuo uematsu
        final fantasy 6=terra theme|tina theme|omen@nobuo uematsu
        final fantasy 7=main theme|prelude|opening@nobuo uematsu
        final fantasy 8=liberi fatali|balamb garden@nobuo uematsu
        final fantasy 9=place i ll return to someday|melodies of life@nobuo uematsu
        final fantasy 10=to zanarkand@nobuo uematsu
        final fantasy 12=main theme|dalmasca estersand
        final fantasy 13=promise|blinded by light
        final fantasy tactics=title|bland logo
        secret of mana=angel fear|fear of heavens|title
        dragon quest=overture|main theme
        kingdom hearts=dearly beloved@yoko shimomura
        kingdom hearts 2=dearly beloved@yoko shimomura
        street fighter 2=title|opening|ryu theme|guile theme
        street fighter 2 turbo=title|opening|ryu theme|guile theme
        super street fighter 2=title|opening|ryu theme|guile theme
        mortal kombat=main theme|title|courtyard|techno syndrome
        sonic hedgehog=green hill zone|green hill|title@masato nakamura
        sonic hedgehog 2=emerald hill zone|emerald hill|chemical plant zone|title@masato nakamura
        sonic hedgehog 3=angel island zone|angel island|title
        sonic and knuckles=mushroom hill zone|title
        sonic cd=sonic boom|you can do anything|title
        sonic adventure=open your heart
        sonic adventure 2=live and learn|escape from city
        streets of rage=streets of rage|main theme|title@yuzo koshiro
        streets of rage 2=go straight|main theme|title@yuzo koshiro
        streets of rage 3=title|fuze
        golden axe=wilderness|title
        altered beast=rise from your grave|title
        ecco dolphin=title|undercaves
        phantasy star 4=title|main theme
        shinobi 3=title|japonesque
        out run=magical sound shower|splash wave
        space harrier=main theme
        crash bandicoot=main theme|title|n sanity beach
        crash bandicoot 2=main theme|title|warp room
        crash bandicoot warped=main theme|title|warp room
        spyro dragon=main theme|title|artisans
        gran turismo=moon over castle
        gran turismo 2=moon over castle
        metal gear solid=main theme|title|best is yet to come
        metal gear solid 2=main theme
        metal gear solid 3=snake eater|main theme
        silent hill=silent hill|main theme|theme@akira yamaoka
        silent hill 2=theme of laura|main theme@akira yamaoka
        resident evil 2=main theme|title|front hall
        resident evil 4=main theme|title|serenity|save theme
        tekken 3=opening|main theme|title
        tomb raider=main theme|title
        tony hawk pro skater 2=superman|guerrilla radio
        parappa rapper=chop chop master onion
        ape escape=main theme|title
        halo=halo theme|main theme|halo@martin o donnell
        halo combat evolved=halo theme|main theme|halo@martin o donnell
        halo 2=halo theme mjolnir mix|mjolnir mix|main theme@martin o donnell
        halo 3=main theme|finish fight|one final effort@martin o donnell
        halo reach=main theme|overture@martin o donnell
        elder scrolls 3 morrowind=nerevar rising|main theme|call of magic@jeremy soule
        elder scrolls 4 oblivion=reign of septims|main theme@jeremy soule
        elder scrolls 5 skyrim=dragonborn|main theme@jeremy soule
        skyrim=dragonborn|main theme@jeremy soule
        witcher 3 wild hunt=main theme|trail|geralt of rivia|sword of destiny@marcin przybylowicz
        witcher 3=main theme|trail|geralt of rivia@marcin przybylowicz
        cyberpunk 2077=rebel path|v|main menu|main theme@p t adamczyk
        elden ring=elden ring|main theme|title
        dark souls=main theme|firelink shrine|character creation@motoi sakuraba
        dark souls 2=main theme|majula@motoi sakuraba
        dark souls 3=main theme|premonition@yuka kitamura
        bloodborne=main theme|omen|night unfurls
        sekiro shadows die twice=sekiro|main theme|title@yuka kitamura
        hollow knight=hollow knight|title|main theme@christopher larkin
        hollow knight silksong=hollow knight silksong|title|main theme@christopher larkin
        hades=no escape|main theme|good riddance@darren korb
        hades 2=main theme|main menu|title
        celeste=prologue|first steps|resurrections|main theme@lena raine
        cuphead=don t deal with devil|floral fury|title@kristofer maddigan
        undertale=once upon time|megalovania@toby fox
        deltarune=beginning|main theme@toby fox
        stardew valley=stardew valley overture|overture|main theme@concernedape
        minecraft=minecraft|sweden|subwoofer lullaby|wet hands@c418
        terraria=overworld day|overworld|title@scott lloyd shelly
        portal=still alive|self esteem fund
        portal 2=want you gone|science is fun|main theme
        half life 2=triage at dawn|cp violation|main theme
        doom=at doom gate|e1m1|main theme|title
        doom eternal=only thing they fear is you|main theme|main menu@mick gordon
        baldur gate 3=main theme|down by river@borislav slavov
        it takes two=main theme|title|it takes two
        rocket league=main theme|rocket league theme|title@mike ault
        forza horizon 5=main theme|title|main menu
        red dead redemption=main theme|born unto trouble
        red dead redemption 2=main theme|unshaken|outlaws from west@woody jackson
        grand theft auto 3=main theme|title
        grand theft auto vice city=vice city theme|main theme|title
        grand theft auto san andreas=theme from san andreas|san andreas theme|main theme@michael hunter
        grand theft auto 4=soviet connection|main theme@michael hunter
        grand theft auto 5=welcome to los santos|main theme|title@oh no
        last of us=last of us|main theme@gustavo santolalla
        last of us part 1=last of us|main theme@gustavo santolalla
        last of us part 2=last of us part 2|main theme|unbound@gustavo santolalla
        god of war=god of war|main theme@bear mccreary
        god of war ragnarok=god of war ragnarok|main theme@bear mccreary
        uncharted drake fortune=nate theme|main theme@greg edmonson
        uncharted 4 thief end=thief end|nate theme|main theme@henry jackman
        horizon zero dawn=aloy theme|main theme
        ghost of tsushima=way of ghost|main theme@ilan eshkeri
        persona 4 golden=shadow world|title@shoji meguro
        persona 5=wake up get up get out there|title@shoji meguro
        persona 5 royal=colors flying high|title@shoji meguro
        nier automata=weight of world|city ruins@keiichi okabe
        nier replicant=ashes of dreams|song of ancients@keiichi okabe
        mass effect=main theme|mass effect theme|vigil
        mass effect 2=suicide mission|illusive man|main theme
        civilization 4=baba yetu@christopher tin
        sid meier civilization 4=baba yetu@christopher tin
        civilization 6=sogno di volare|main theme@christopher tin
        sid meier civilization 6=sogno di volare|main theme@christopher tin
        outer wilds=outer wilds|main title|timber hearth@andrew prahlow
        disco elysium=instrument of surrender|main theme
        ori and blind forest=ori lost in storm|main theme|light of nibel@gareth coker
        shovel knight=main theme|strike earth@jake kaufman
        hotline miami=hydrogen|title
        katana zero=title|main theme
        dead cells=prisoner awakening|title
        balatro=main theme
        among us=main theme|title
        subnautica=main theme|title|abandon ship
        no man sky=supermoon|main theme
        death stranding=main theme|don t be so serious
        monster hunter world=main theme|title|stars at our backs
        monster hunter wilds=main theme|title
        deep rock galactic=main theme|title
        left 4 dead 2=main theme|title
        team fortress 2=main theme|team fortress 2
        counter strike 2=main menu|main theme
        overwatch 2=main theme|victory
        diablo 2=tristram|wilderness
        warcraft 3=main theme|title
        starcraft=terran theme|terran 1|main theme
        command and conquer red alert=hell march@frank klepacki
        command and conquer red alert 2=hell march 2@frank klepacki
        age of empires 2=main theme|shamburger|title
        monkey island=main theme|title|opening
        secret of monkey island=main theme|title|opening
    """
    private val KNOWN: Map<String, List<String>> = TABLE.trimIndent().trim().lines().associate { l -> l.substringBefore('=').split(' ').filter { it !in SMALL }.joinToString(" ") to l.substringAfter('=').substringBefore('@').split('|') }

    private val MADE_BY: Map<String, String> = TABLE.trimIndent().trim().lines().filter { '@' in it }
        .associate { l -> l.substringBefore('=').split(' ').filter { it !in SMALL }.joinToString(" ") to l.substringAfter('@') }

    private val MARKS = Regex("\\p{M}+")
    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "xi" to "11", "xii" to "12", "xiii" to "13", "xiv" to "14", "xv" to "15", "xvi" to "16")
    /**
     * What a store adds to a name that the game's music never says. (Gold, Ultimate, Deluxe only as
     * an "edition": Pokemon Gold and Super Smash Bros. Ultimate are games; function critic 16.)
     */
    private val EDITIONS = Regex("(?i)[\\s:\\-–]*\\b((game of the year|goty|director'?s cut)( edition)?|(definitive|complete|special|anniversary|enhanced|ultimate|deluxe|gold|legendary|standard|premium|digital)( \\w+)? edition)\\b.*$|\\b(remastered|hd remaster)\\b.*$")

    /** A text's words, plain: no accents, no case, roman numerals as numbers, no small words. */
    fun words(t: String): List<String> =
        Normalizer.normalize(t, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
            .replace("'", " ").replace("\u2019", " ").replace("&", " and ")
            .split(NOT_WORD).filter { it.isNotEmpty() }
            .map { ROMAN[it] ?: it }
            .filter { it !in SMALL }

    /** The game's name without a store's edition, a region or the dump's marks. */
    fun plain(title: String): String {
        var t = title.replace(BRACKETS, " ").replace("\u2122", "").replace("\u00AE", "").trim()
        // ("Legend of Zelda, The - A Link to the Past", as the dumps write it)
        t = t.replace(Regex(", The\\b"), "")
        val cut = t.replace(EDITIONS, "").trim()
        return if (cut.length >= 3) cut else t
    }

    /** The one-letter numerals, only where a name can hold one: "Grand Theft Auto V", "Final Fantasy X", "Part I"; "Mega Man X" keeps its own. */
    private fun gameWords(title: String): List<String> {
        val w = words(plain(title))
        return w.mapIndexed { i, x ->
            when {
                x == "v" && i > 0 -> "5"
                x == "x" && i == 2 && w.take(2) == listOf("final", "fantasy") -> "10"
                x == "i" && i > 0 && (w[i - 1] == "part" || w[i - 1] == "episode") -> "1"
                else -> x
            }
        }
    }

    fun keyOf(title: String): String = gameWords(title).joinToString(" ")

    private val VERSION = Regex("(?i)\\s+version\\b")
    private val TAIL = Regex("\\s+-\\s+|:\\s+")

    /**
     * The names a game goes by, its whole one first: ROMs are named by a list that writes more than
     * anybody says ("Pokemon - Red Version", "Donkey Kong Country 2 - Diddy's Kong Quest"), and two of
     * the Super Nintendo's Final Fantasies had other numbers there.
     */
    fun names(title: String, console: String?): List<String> {
        val whole = plain(title)
        val short = whole.replace(VERSION, "").trim()
        val out = LinkedHashSet<String>()
        if (console == "SNES") when (keyOf(whole)) { "final fantasy 3" -> return listOf("Final Fantasy VI"); "final fantasy 2" -> return listOf("Final Fantasy IV") }
        out += short
        val parts = short.split(TAIL, limit = 2)
        if (parts.size == 2) {
            // (before the dash only where that is a game by itself, its number in it: "Castlevania III";
            // "The Legend of Zelda" is a whole family)
            if (gameWords(parts[0]).size > 1 && gameWords(parts[0]).any { it.toIntOrNull() != null }) out += parts[0].trim()
            if (words(parts[1]).size > 1 || keyOf(parts[1]) in KNOWN) out += parts[1].trim()
        }
        return out.toList()
    }

    /** The theme's own names, for the games that have them. */
    fun known(title: String, console: String? = null): List<String> = names(title, console).firstNotNullOfOrNull { KNOWN[keyOf(it)] }.orEmpty()

    private fun madeBy(title: String, console: String?): String? = names(title, console).firstNotNullOfOrNull { MADE_BY[keyOf(it)] }

    /** What to ask for, the best first. */
    fun asks(title: String, console: String?): List<String> {
        val all = names(title, console)
        // (as people write it: the name the table knows it by, else the shortest whole one)
        val name = all.firstOrNull { keyOf(it) in KNOWN } ?: all.first()
        val own = known(title, console).firstOrNull() ?: "main theme"
        val said = when (own) { "title" -> "title theme"; "opening", "intro", "menu" -> "$own theme"; else -> own }
        val maker = madeBy(title, console)
        return listOfNotNull(
            // (the maker's own record first, where there is one)
            maker?.let { "$name $said $it" },
            "$name $said ost" + (console?.let { " $it" } ?: ""),
            "$name main theme" + (console?.let { " $it" } ?: " ost"),
            "$name title theme ost"
        ).distinct()
    }

    /** "Overworld (From "Super Mario World")": how players of other people's music name it. */
    private val FROM = Regex("(?i)[(\\[]\\s*(as heard )?(from|in)\\b")

    private val LATER_PART = Regex("(?i)\\b(pt|part)\\.? *(2|3|4|ii|iii|iv)\\b")
    private val RECENT = Regex("(?i)\\b\\d+ (hour|day|week|month)s? ago")
    private val VIEWS = Regex("(?i)([\\d.,]+)\\s*([KMB]?) views")

    /** How many have seen a video, as its line says it ("1.2M views"). */
    private fun views(line: String): Double? = VIEWS.find(line)?.let { m ->
        val n = (if (m.groupValues[2].isEmpty()) m.groupValues[1].replace(",", "").replace(".", "") else m.groupValues[1].replace(",", ".")).toDoubleOrNull()
        n?.times(when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 })
    }

    /** What each console is called in an upload's title: the same game's music on another one is other music. */
    private val CONSOLES: List<Pair<Set<String>, List<String>>> = listOf(
        setOf("NES", "Famicom Disk") to listOf("nes", "famicom", "nintendo entertainment system"),
        setOf("SNES") to listOf("snes", "super nintendo", "super famicom", "super nes"),
        setOf("N64") to listOf("n64", "nintendo 64"),
        setOf("Game Boy", "GB Color") to listOf("gb", "gbc", "game boy", "gameboy", "game boy color", "gameboy color"),
        setOf("GBA") to listOf("gba", "game boy advance", "gameboy advance"),
        setOf("DS") to listOf("nds", "nintendo ds", "ds", "3ds"),
        setOf("GameCube") to listOf("gamecube", "gcn", "ngc"),
        setOf("Wii") to listOf("wii", "wii u"),
        setOf("Mega Drive", "Mega-CD", "32X") to listOf("genesis", "mega drive", "megadrive", "sega cd", "mega cd", "32x"),
        setOf("Master System", "Game Gear") to listOf("master system", "game gear", "sms"),
        setOf("Saturn") to listOf("saturn"), setOf("Dreamcast") to listOf("dreamcast"),
        setOf("PlayStation") to listOf("psx", "ps1", "playstation"), setOf("PS2") to listOf("ps2", "playstation 2"), setOf("PSP") to listOf("psp"),
        setOf("Arcade", "Neo Geo") to listOf("arcade", "neo geo"),
        emptySet<String>() to listOf("switch", "ps3", "ps4", "ps5", "xbox", "amiga", "c64", "commodore 64")
    ).map { (who, says) -> who to says.map { words(it).joinToString(" ") }.sortedByDescending { it.length } }

    /** Whether [said] names another console than [console], and not that one too. */
    private fun elsewhere(said: List<String>, console: String, game: List<String>): Boolean {
        var t = " " + said.filter { it !in game || it == "64" }.joinToString(" ") + " "
        var own = false
        var other = false
        // (the longest names first, each taken out as it is found: "game boy advance" is no "game boy")
        CONSOLES.flatMap { (who, says) -> says.map { who to it } }.sortedByDescending { it.second.length }.forEach { (who, name) ->
            if (" $name " in t) { t = t.replace(" $name ", " "); if (console in who) own = true else other = true }
        }
        return other && !own
    }

    /**
     * Whether [left] (a title without the game's own name) names another of its series too: "Title
     * Theme (Mario Kart 64) - Mario Kart World (OST)" is Mario Kart World's own take on it.
     */
    private fun sister(left: List<String>, game: List<String>, tracks: List<String>): Boolean {
        val n = game.indexOfFirst { it.toIntOrNull() != null }
        val family = game.take(if (n > 0) n else game.size - 1)
        if (family.size < 2) return false
        for (i in 0..left.size - family.size) {
            if (left.subList(i, i + family.size) != family) continue
            if (left.subList(i, left.size).take(game.size) == game) continue
            val next = left.getOrNull(i + family.size) ?: continue
            if (next !in HARMLESS && next !in tracks) return true
        }
        return false
    }

    /** Games made in pairs and threes, whose music is put up under all their names at once: "Pokemon Red & Blue - Title Screen". */
    private val PAIRS: List<Set<String>> = listOf(
        setOf("red", "blue", "yellow", "green"), setOf("gold", "silver", "crystal"), setOf("ruby", "sapphire", "emerald"), setOf("firered", "leafgreen"),
        setOf("diamond", "pearl", "platinum"), setOf("black", "white"), setOf("sun", "moon"), setOf("sword", "shield"), setOf("scarlet", "violet"), setOf("heartgold", "soulsilver")
    )

    /** [w] with a pair's names read as [game]'s own, where [game] is one of them. */
    private fun paired(w: List<String>, game: List<String>): List<String> {
        if (game.size != 2) return w
        val set = PAIRS.firstOrNull { game[1] in it } ?: return w
        val i = w.indexOf(game[0])
        if (i < 0) return w
        var j = i + 1
        while (j < w.size && (w[j] in set || w[j] == "and" || w[j] == "version" || w[j] == "versions")) j++
        return if (game[1] in w.subList(i + 1, j)) w.subList(0, i) + game + w.subList(j, w.size) else w
    }

    /** Later games of the families in [KNOWN] that have no line of their own there. */
    private val LATER = listOf(
        "legend of zelda breath of the wild", "legend of zelda tears of the kingdom", "legend of zelda echoes of wisdom", "legend of zelda spirit tracks", "legend of zelda phantom hourglass",
        "legend of zelda link between worlds", "legend of zelda four swords", "legend of zelda tri force heroes", "final fantasy x 2", "final fantasy 11", "final fantasy 14", "final fantasy 15", "final fantasy 16",
        "final fantasy crystal chronicles", "final fantasy type 0", "super smash bros ultimate", "super smash bros wii u", "super smash bros 3ds", "donkey kong bananza", "donkey kong jungle beat", "donkey kong land"
    ).map { words(it) }
    private val EVERY by lazy { KNOWN.keys.map { it.split(' ') } + LATER }

    /** The longer names in [EVERY] that begin with [game]'s, or have it in them: its family's other games. */
    private fun family(game: List<String>) = EVERY.filter { it.size > game.size && it.holds(game) >= 0 && it !in SAME }
    /** Longer names of the very same game (or of one with the same music). */
    private val SAME by lazy {
        listOf("halo combat evolved", "witcher 3 wild hunt", "elder scrolls 5 skyrim", "legend of zelda link to past", "legend of zelda link awakening dx", "mike tyson punch out", "secret of monkey island",
            "street fighter 2 turbo", "super street fighter 2", "last of us part 1", "sid meier civilization 4", "sid meier civilization 6").map { words(it) }.toSet()
    }

    private val PARTS = Regex("\\s+[-\u2013\u2014|\u2022~]+\\s+|[(\\[)\\]\"]|\\s*//\\s*")

    /** Beside a game's name they make another game of it. */
    private val ANOTHER = setOf("new", "returns", "wonder", "odyssey", "maker", "3d", "deluxe", "advance", "remake", "reignited", "tropical", "land", "party", "tour", "2d", "anniversary", "rebirth", "crossbell", "allstars")

    /** Someone else's take on it, or something that is no music at all. */
    private val NOT_IT = setOf(
        "cover", "covers", "organ", "remix", "remixed", "remixes", "piano", "guitar", "metal", "rock", "orchestral", "orchestra", "orchestrated", "symphonic",
        "lofi", "trap", "slowed", "reverb", "mashup", "acapella", "cappella", "exploring", "exploration", "combat", "battle", "edit", "acoustic", "ringtone", "tutorial", "karaoke", "reaction", "reacts", "trailer", "teaser",
        "gameplay", "longplay", "walkthrough", "playthrough", "speedrun", "review", "remake", "remade", "synthwave", "jazz", "violin", "flute", "cello",
        "ukulele", "marimba", "edm", "dubstep", "phonk", "live", "concert", "arrangement", "arranged", "arrange", "medley", "boosted", "earrape", "parody",
        "unused", "beta", "fanmade", "recreation", "recreated", "synthesia", "sheet", "drum", "drums", "bass", "techno", "house", "hardstyle", "nightcore",
        "8bit", "16bit", "chiptune", "soundfont", "midi", "restored", "reimagined", "rearranged", "acappella", "choir", "saxophone", "sax", "trumpet", "harp",
        "kalimba", "otamatone", "vs", "versus", "ranking", "ranked", "tier", "explained", "analysis", "evolution", "comparison", "but", "if", "every", "all",
        "rap", "lyrics", "nightmare", "mix", "bootleg", "flip", "hiphop", "beat", "beats", "instrumental", "ambience", "ambient", "sleep", "study", "relaxing", "dance",
        "movie", "film", "trailers", "commercial", "ad", "unboxing", "how", "making", "documentary", "podcast", "interview", "sfx", "sounds", "ending", "credits", "boss", "death", "over"
    )
    private val NOT_PAIRS = listOf("lo fi", "8 bit", "16 bit", "music box", "fan made", "full ost", "full soundtrack", "complete soundtrack", "complete ost", "full album", "bass boosted", "in style", "hip hop", "drum and", "original song", "inspired by", "10 hours", "1 hour", "one hour", "sound effects")

    /** Words any upload of game music may carry without saying it is another piece. */
    private val HARMLESS = setOf(
        "ost", "soundtrack", "original", "official", "music", "game", "video", "sound", "track", "audio", "hq", "hd", "high", "quality", "extended", "version",
        "theme", "song", "main", "title", "screen", "menu", "opening", "intro", "from", "in", "by", "and", "for", "on", "bgm", "full", "vol", "volume", "disc", "cd",
        "nintendo", "sega", "sony", "playstation", "ps1", "psx", "ps2", "ps3", "ps4", "ps5", "psp", "xbox", "snes", "nes", "n64", "gb", "gbc", "gba", "ds", "gamecube", "gcn", "wii",
        "super", "entertainment", "system", "game", "boy", "color", "advance", "genesis", "mega", "drive", "megadrive", "saturn", "dreamcast", "pc", "steam", "switch", "arcade",
        "famicom", "4k", "1080p", "60fps", "stereo", "remastered", "loop", "looped", "topic", "ver", "with", "is", "at", "part", "pt", "1", "i", "no", "copyright", "gamerip", "rip", "ogg", "mp3", "flac", "season"
    )
    private val CONTEXT = setOf("ost", "soundtrack", "bgm", "gamerip", "nintendo", "sega", "playstation", "snes", "nes", "n64", "gba", "gbc", "gamecube", "wii", "genesis", "megadrive", "xbox", "psx", "ps1", "ps2", "game", "games", "steam", "vgm")

    /** Who makes the games' own music, and the labels and studios that put it out: a song of theirs is the real one. */
    private val MAKERS: List<List<String>> by lazy {
        """
        koji kondo|david wise|eveline novakovic|eveline fischer|robin beanland|grant kirkhope|graeme norgate|nobuo uematsu|yasunori mitsuda|masato nakamura|jun senoue
        yuzo koshiro|mahito yokota|kenta nagata|toru minegishi|asuka hayazaki|asuka ohta|ryo nagamatsu|kazumi totaka|hirokazu tanaka|hip tanaka|junichi masuda|go ichinose
        shota kageyama|toby fox|c418|lena raine|concernedape|christopher larkin|darren korb|borislav slavov|jeremy soule|inon zur|marcin przybylowicz|mikolai stroinski
        percival|p t adamczyk|piotr adamczyk|paul leonard morgan|martin o donnell|marty o donnell|martin odonnell|michael salvatori|neil davidge|kazuma jinnouchi|gustavo santolalla|mac quayle
        bear mccreary|gareth coker|jesper kyd|brian tyler|lorne balfe|austin wintory|akira yamaoka|michiru yamane|kinuyo yamashita|motoi sakuraba|yuka kitamura
        tsukasa saitoh|shoi miyazawa|hideki naganuma|mick gordon|bobby prince|trent reznor|kelly bailey|mike morasky|disasterpeace|jake kaufman|danny baranowsky
        jim guthrie|ben prunty|yoko shimomura|masashi hamauzu|takeharu ishimoto|keiichi okabe|monaca|shoji meguro|manaka kataoka|yasuaki iwata|hajime wakai|shiho fujii
        james phillipsen|kenji yamamoto|minako hamano|soyo oka|taro bando|ryoji yoshitomi|naoto kubo|mike ault|jason graves|woody jackson|craig conner|bill elm
        kristofer maddigan|joel corelitz|harry gregson williams|ludvig forssell|norihiko hibino|garry schyman|steve jablonsky|kevin riepl|jack wall|sam hulick|clint mansell
        stephen barton|gordy haab|nathan mccree|peter connelly|tim follin|geoff follin|rob hubbard|martin galway|barry leitch|allister brimble|chris huelsbeck|matt uelmen
        derek duke|russell brower|glenn stafford|jason hayes|frank klepacki|bill brown|christopher lennertz|michael giacchino|harumi fujita|manami matsumae|takashi tateishi
        yasuaki fujita|kumi yamaga|hitoshi sakimoto|koichi sugiyama|kow otani|michiko naruke|noriyuki iwadare|falcom sound team|sega sound team|capcom sound team|konami kukeiha club
        atlus sound team|namco sounds|bandai namco|zuntata|snk sound team|nintendo|sega|square enix|rockstar games|cd projekt red|bungie|supergiant games|fromsoftware|ea games soundtrack
        ubisoft music|playground games|larian studios|hazelight|bethesda|blizzard entertainment|riot games|epic games|psyonix|valve|mojang|atlus|konami|capcom|namco|taito|rare|team cherry
        """.trim().split('|', '\n').map { words(it) }.filter { it.isNotEmpty() }
    }

    /** Channels known for playing game music themselves, or for passing other music off as it. */
    private val NOT_BY = listOf(
        "siivagunner", "giivasunner", "the greatest bits", "gamechops", "insaneintherainmusic", "smooth mcgroove", "arcade player", "orchestra cinematique", "london philharmonic",
        "8 bit big band", "8 bit arcade", "8 bit instrumental", "qumu", "vgr", "video game players", "lullaby", "lullabies", "music box", "gamer boy", "game over", "marcus hedges", "piano", "organ",
        "guitar", "cover", "covers", "remix", "remixes", "tribute", "kids", "ensemble", "string quartet", "big band", "the marcus hedges trend orchestra", "video games live", "bit brigade",
        "miracle of sound", "the living tombstone", "geek music", "epic orchestra", "l orchestra", "game music collective", "various artists",
        "kyle athayde", "mike neumeyer", "kiseki", "ludopatas", "samuel kim", "andrew moniz", "harmony river", "teracmusic", "little v", "caleb hyles", "jonathan young", "richaadeb", "familyjules",
        "string player gamer", "taylor davis", "lindsey stirling", "malinda", "geoff castellucci", "colm mcguinness", "falkkone", "8 beats vgm", "vasaria project", "mellow yoyo", "kyle throw", "orchestral fantasy"
    ).map { words(it) }

    /** Whether [by] is one of those who make games' music (a rip's uploader is not, and isn't named as if they were). */
    fun maker(by: String): Boolean = words(by).let { w -> (MAKERS + MADE).any { w.isBy(it) } }
    /** (a name of one word is the whole channel's: "Nintendo Metalheads" is a band, no Nintendo) */
    private fun List<String>.isBy(m: List<String>): Boolean = if (m.size > 1) holds(m) >= 0 else m.isNotEmpty() && this - OF_A_CHANNEL == m
    private val OF_A_CHANNEL = setOf("music", "official", "topic", "channel", "vevo", "soundtrack", "soundtracks", "ost", "america", "europe", "games", "studios")
    private val MADE by lazy { MADE_BY.values.distinct().map { words(it) } }

    private fun List<String>.holds(part: List<String>): Int {
        if (part.isEmpty() || part.size > size) return -1
        for (i in 0..size - part.size) if (subList(i, i + part.size) == part) return i
        return -1
    }

    /**
     * How surely [hit] is the main theme of [title] (played on [console]), in points; null: it isn't.
     */
    fun score(title: String, console: String?, hit: Hit): Float? = judge(title, console, hit)?.score

    private fun judge(title: String, console: String?, hit: Hit): Picked? =
        names(title, console).mapIndexedNotNull { i, n -> judge(n, title, console, hit)?.let { if (i == 0) it else Picked(hit, it.score - 0.2f, it.first) } }.maxByOrNull { it.score }

    private fun judge(name: String, title: String, console: String?, hit: Hit): Picked? {
        val game = gameWords(name)
        if (game.isEmpty() || hit.ms !in 20_000L..15 * 60_000L && hit.ms != 0L) return null
        val said = paired(gameTitleWords(hit.title, game), game)
        val rest = words(hit.by) + paired(words(hit.line), game)
        val around = said + rest
        val who = words(hit.by)
        if (NOT_BY.any { who.holds(it) >= 0 }) return null
        val its = madeBy(title, console)?.let { words(it) }?.let { m -> who.isBy(m) } == true
        val real = its || MAKERS.any { m -> who.isBy(m) || (m.size > 1 && said.holds(m) >= 0) }
        val tracks = known(title, console).map { words(it) }.filter { it.isNotEmpty() }

        if (console != null && elsewhere(said, console, game)) return null
        // Someone else's take, or a piece that says it is another
        // (the same game by its longer name: that name's words are its own)
        val longer = SAME.filter { said.holds(it) >= 0 && it.holds(game) >= 0 }.flatten()
        val allowed = (game + tracks.flatten() + longer).toSet()
        if (said.any { it in NOT_IT && it !in allowed }) return null
        val flat = " " + said.joinToString(" ") + " "
        if (NOT_PAIRS.any { " ${words(it).joinToString(" ")} " in flat && !allowed.containsAll(words(it)) }) return null

        // The game's whole name, in the title in its order, else among what stands beside it (a song
        // of a soundtrack album says the game on the album's line)
        val at = said.holds(game)
        val inTitle = at >= 0
        val beside = !inTitle && rest.holds(game) >= 0
        // (a subtitle one leaves out: "Symphony of the Night" for "Castlevania: Symphony of the Night")
        val loose = !inTitle && !beside && game.size >= 3 && around.containsAll(game)
        if (!inTitle && !beside && !loose) return null
        // (its sequel: the name with a number after it)
        val after = if (inTitle) said.getOrNull(at + game.size) else rest.getOrNull(rest.holds(game) + game.size)
        if (!loose && after != null && after.toIntOrNull()?.let { it in 2..20 } == true && game.last().toIntOrNull() == null && "$after" !in tracks.flatten()) return null

        if (inTitle && (after in ANOTHER || said.getOrNull(at - 1) in ANOTHER)) return null

        val left = if (inTitle) said.subList(0, at) + said.subList(at + game.size, said.size) else said
        if (sister(left, game, tracks.flatten())) return null
        // (the first of a family, whose name every later one begins with: not where a later one is
        // named, nor where a word of its own follows the name; function critic 16)
        val itself = gameWords(title)
        val others = family(game).filter { itself.holds(it) < 0 }
        if (others.isNotEmpty()) {
            val text = said + listOf("|") + rest
            if (others.any { o -> text.holds(o) >= 0 }) return null
            for (piece in hit.title.split(PARTS)) {
                val w = gameTitleWords(piece, game)
                if (SAME.any { w.holds(it) >= 0 }) continue
                val next = w.holds(game).takeIf { it >= 0 }?.let { w.getOrNull(it + game.size) } ?: continue
                if (next !in HARMLESS && next !in tracks.flatten() && next.toIntOrNull() == null && MAKERS.none { m -> next in m } && next !in who) return null
            }
        }
        var p = 0f
        // What says it is the theme: its own name first, else the plain words for one
        val ti = tracks.indexOfFirst { t -> left.holds(t) >= 0 || (t == game && (left - HARMLESS).isEmpty()) }
        val l = " " + left.joinToString(" ") + " "
        val plainTheme = when {
            " main theme " in l || " theme song " in l || " main title " in l -> 4f
            " title theme " in l || " title screen " in l || " title music " in l || " titlescreen " in l -> 3.8f
            " main menu " in l || " menu theme " in l -> 3f
            " theme " in l || " title " in l -> 2.8f
            " opening " in l || " intro " in l -> 2.2f
            " overworld " in l -> 2f
            else -> 0f
        }
        val named = if (ti >= 0) (4.2f - 0.35f * ti).coerceAtLeast(2.4f) else 0f
        p += maxOf(plainTheme, named)
        // (a song called just as its game, on the game's own soundtrack: the title track)
        if (p == 0f && hit.song && said == game && rest.any { it in CONTEXT }) p += 3f
        if (p == 0f) return null

        p += if (inTitle) 1.5f else if (beside) 1.2f else 0.4f
        if (around.any { it in CONTEXT }) p += 0.8f
        if (console != null && words(console).let { c -> c.isNotEmpty() && around.holds(c) >= 0 }) p += 0.5f
        // A song on YouTube Music is somebody's record: the maker's own is the surest there is, and one
        // by a name that makes no game music is nearly always their own playing of it (the CI's first
        // look found "Overworld (from Super Mario World)" by a lullaby group). A video of the game's
        // sound is as a rule the game's sound itself, whoever put it there
        if (real) p += (if (hit.song) 1.4f else 0.7f) + (if (its) 0.5f else 0f)
        else if (hit.song) {
            val album = words(hit.line)
            val record = album.holds(game) >= 0 && (album.any { it == "ost" || it == "soundtrack" || it == "score" })
            p -= if (record) 0.4f else 2.6f
        }
        if (!real && FROM.containsMatchIn(hit.title)) p -= 1.6f
        // (a video very many have heard is the one they know from the game; one with a hundred views
        // may be anything at all)
        if (!hit.song) views(hit.line)?.let { v -> p += ((kotlin.math.log10(v.coerceAtLeast(1.0)) - 4.3) * 0.32).toFloat().coerceIn(-0.9f, 0.6f) }
        // (put up in the last months: for an old game it is nearly always somebody's new take on it)
        if (!hit.song && !real && RECENT.containsMatchIn(hit.line)) p -= 0.6f
        // A new machine's or a remade version's, and the second or third part of it: not the one
        if (" switch 2 " in flat && "switch" !in game) p -= 1f
        if ("remastered" in said && "remastered" !in game) p -= 0.5f
        if (LATER_PART.containsMatchIn(hit.title)) p -= 0.6f
        // (made longer by whoever put it up)
        if ("extended" in said && !real) p -= 0.4f
        if (hit.ms in 40_000L..6 * 60_000L) p += 0.4f else if (hit.ms > 8 * 60_000L) p -= 0.6f
        // Words that are neither the game's, the theme's nor any upload's: another piece, or another game
        val own = (tracks.getOrNull(ti).orEmpty() + game + longer).toSet()
        val strange = left.filter { it !in HARMLESS && it !in own && !it.all { c -> c.isDigit() } }.distinct()
        p -= 0.55f * strange.size
        if (loose) p -= 0.8f
        // (a name of one common word needs the game said somewhere: "Journey", "Control")
        if (game.size == 1 && !real && around.none { it in CONTEXT }) p -= 2f
        return Picked(hit, p, first = tracks.isEmpty() || ti == 0 || plainTheme >= 3.8f)
    }

    /** A hit's title in words, its one-letter numerals read as the game's own name reads them. */
    private fun gameTitleWords(t: String, game: List<String>): List<String> {
        val w = words(t)
        return w.mapIndexed { i, x ->
            when {
                x == "v" && i > 0 && "5" in game -> "5"
                x == "x" && i > 0 && "10" in game -> "10"
                x == "i" && i > 0 && w[i - 1] == "part" && "1" in game -> "1"
                else -> x
            }
        }
    }

    /** [hits] that are the game's theme, the surest first, one of each recording; earlier in a search's answer breaks a tie. */
    fun ranked(title: String, console: String?, hits: List<Hit>): List<Picked> =
        hits.distinctBy { it.id }.withIndex()
            .mapNotNull { (i, h) -> judge(title, console, h)?.let { Picked(h, it.score - 0.03f * i.coerceAtMost(20), it.first) } }
            .sortedByDescending { it.score }

    /** The one to play, or null where none is sure enough. */
    fun pick(title: String, console: String?, hits: List<Hit>): Picked? = ranked(title, console, hits).firstOrNull { it.score >= SURE }

    /** Words that say it is the theme, kept in what is shown of its name. */
    private val SAYS = setOf("theme", "song", "main", "title", "screen", "menu", "opening", "intro", "part", "1", "with", "is", "at", "from", "in", "for", "on", "by")
    private val PIECES = Regex("\\s+[-\u2013\u2014|\u2022~]+\\s+|:\\s+|\\s*//\\s*")

    /**
     * A theme's name as the OS says it: "Super Mario World OST - Overworld Theme (HD)" is "Overworld
     * Theme"; where nothing but the game's name and an upload's words are in it, "Main theme".
     */
    fun shown(hit: String, title: String): String {
        val game = gameWords(title).toSet()
        val noise = HARMLESS - SAYS + SMALL
        fun idle(token: String, also: Set<String>) = gameTitleWords(token, game.toList()).all { it in also }
        for (piece in hit.replace(BRACKETS, " ").split(PIECES)) {
            var t = piece.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            t = t.dropWhile { idle(it, game + noise) }.dropLastWhile { idle(it, noise) }
            // (what is left of the game's own name after a word of it was kept says nothing either)
            if (t.isEmpty() || idle(t.joinToString(" "), game + noise)) continue
            val s = t.joinToString(" ").trim(' ', '-', '"', '\'', '.', ',', '\u201C', '\u201D')
            if (s.length >= 3) return s.replaceFirstChar { it.uppercase() }
        }
        return "Main theme"
    }
}
