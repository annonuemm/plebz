package com.edde746.plezy.presentation.explore

import com.edde746.plezy.strings.T
import kotlin.random.Random

/** Plebz: a film or series whose scene stands on Explore's stage while the focus rests on a genre, an award or a decade. */
data class PlebzClassic(val key: String, val year: Int, val picture: String, val title: String, val germanTitle: String?) {
    /** The title as the interface's language has it: German, else the international one. */
    val shownTitle: String get() = germanTitle?.takeIf { T.locale.startsWith("de") } ?: title
}

/**
 * Plebz: the classics of Plex's genre, award and decade tiles (the user's idea 2026-12-23): titles that shaped a genre, won
 * the award, stand for the decade. Titles and pictures are picked by hand: an automatic choice brings posters, lettering and glaring white.
 *
 * One per line: the last part of the tile's address, the year, the picture (`plex:` Plex's own, `tmdb:` TMDB's, both
 * public), the title, and the German title where it is another.
 */
object PlebzClassics {
    private const val GENRES = """
action|1988|plex:8/gracenote/8b2c6dd5577a1230aa531847614471bd.jpg|Die Hard|Stirb langsam
action|1991|plex:c/gracenote/c1496e203520b26fe1c634bf666c945b.jpg|Terminator 2: Judgment Day|Terminator 2 – Tag der Abrechnung
action|2001|tmdb:be6mDIMv7cg8duWkcYVnTB8rphO.jpg|24
animation|1995|plex:4/gracenote/4796fc53d61898464d5018dbe0db2cdc.jpg|Toy Story
animation|1994|plex:c/gracenote/cd5b68524d45f8d1cb007835ddc2d327.jpg|The Lion King|Der König der Löwen
animation|1989|tmdb:8HHJUncPJ30rmYAuSRYjHpz2B3R.jpg|The Simpsons|Die Simpsons
anime|1988|plex:0/gracenote/0b48cc19dbdb2ed6670afe0f7e447325.jpg|Akira
anime|2001|plex:9/gracenote/94fc4aa010ba24f0be13121b891de275.jpg|Spirited Away|Chihiros Reise ins Zauberland
anime|1995|tmdb:awR8ZpAmieF0Pnc1AXxcCbEUjug.jpg|Neon Genesis Evangelion
comedy|1988|plex:3/gracenote/3f5b45308c03a803c85c74cf8f4f6350.jpg|The Naked Gun|Die nackte Kanone
comedy|1998|plex:4/gracenote/4351a8c7b5221698850cb2436d7ffca3.jpg|The Big Lebowski
comedy|1994|tmdb:l0qVZIpXtIo7km9u5Yqh0nKPOr5.jpg|Friends
crime|1972|plex:2/gracenote/296e6e25bddf8c7fc42696d501047816.jpg|The Godfather|Der Pate
crime|1994|plex:f/gracenote/f759dd57b262d05fbbe8a68b799ef8fa.jpg|Pulp Fiction
crime|1999|tmdb:lNpkvX2s8LGB0mjGODMT4o6Up7j.jpg|The Sopranos|Die Sopranos
documentary|2002|plex:9/gracenote/9096da9ac91117eab550f53006e615d2.jpg|Bowling for Columbine
documentary|1980|tmdb:hjJ5XDKP7XY2ADUuMdHM5NsC32s.jpg|Cosmos|Unser Kosmos
documentary|2006|tmdb:rsQDFOcMvmX93MNot0bwLaRi9hK.jpg|Planet Earth|Planet Erde
drama|1994|plex:6/plex/65457b04-6728-43e5-8e21-adbecf30b7e9.jpg|The Shawshank Redemption|Die Verurteilten
drama|1994|plex:6/gracenote/6830141bbc878554bc6fd0e03cec8a3a.jpg|Forrest Gump
drama|2007|plex:f/plex/f0e48f9d-08ef-498f-a03c-78882708ee8f.jpg|Mad Men
family|1982|plex:9/gracenote/9ba14acb646d139938e91a53fefa08fa.jpg|E.T. the Extra-Terrestrial|E.T. – Der Außerirdische
family|1990|plex:1/gracenote/1fc094bfd9ebed695cdd4680f6d131fb.jpg|Home Alone|Kevin – Allein zu Haus
family|1969|tmdb:kXodjrgzRTtQo6CnAkHbhlzZlcj.jpg|Pippi Longstocking|Pippi Langstrumpf
horror|1973|plex:3/gracenote/39a53381489a52274c4f75ffa7086cac.jpg|The Exorcist|Der Exorzist
horror|1980|tmdb:nsdlqiQ6A1yoBk4zcRGTAxEfNvT.jpg|The Shining|Shining
horror|2010|tmdb:rAOjnEFTuNysY7bot8zonhImGMh.jpg|The Walking Dead
music|1952|plex:d/gracenote/dae6a61f9bcaf5b080cf12ec97f45b94.jpg|Singin' in the Rain
music|2018|plex:3/gracenote/39667cc48bcd5ba4a29e89861e3585c1.jpg|Bohemian Rhapsody
music|2009|tmdb:1orqm4lN8VtYGlxZ1g12ip6iwmG.jpg|Glee
news|1976|plex:c/gracenote/c63cc7a07fbba4380ef4c46f891b26a8.jpg|Network
news|2005|plex:a/gracenote/a403e07937a1f9a8b644d7f22987ebd8.jpg|Good Night, and Good Luck
news|2012|tmdb:oNNdRpSQSdRIaWnSFejhw1qk51K.jpg|The Newsroom
reality|1998|plex:3/gracenote/368dde6a7456600332c5d6e6c3351692.jpg|The Truman Show|Die Truman Show
reality|2000|tmdb:5SLmUSlnfCthn5zjoQqZY3zZJWi.jpg|Survivor
reality|2001|tmdb:mSkisNewxu55Ivar5EubhcIuoqn.jpg|The Amazing Race
romance|1942|plex:f/gracenote/fe229ba4f0a13c52312d337d9016911a.jpg|Casablanca
romance|1987|plex:7/gracenote/70ce9f95d4899055e9503bbd8564d053.jpg|Dirty Dancing
romance|1995|tmdb:amoe10ywtaEdzSXGnE3Zfs8WAt3.jpg|Pride and Prejudice|Stolz und Vorurteil
sci-fi-and-fantasy|1977|plex:a/gracenote/a029dca554fb275d7dfedc2433fcf3e0.jpg|Star Wars|Krieg der Sterne
sci-fi-and-fantasy|1982|plex:f/gracenote/f5a0ba5708057e03cc3c9fa07c1d3812.jpg|Blade Runner
sci-fi-and-fantasy|1966|tmdb:ywK4VrR7vL56mDGXDLMtFypwqA8.jpg|Star Trek|Raumschiff Enterprise
thriller|1960|plex:a/gracenote/a267c41efe0ec43aa34df097ee954e06.jpg|Psycho
thriller|1991|plex:1/gracenote/17ca4b54501a4279b5f2052861d7f7bf.jpg|The Silence of the Lambs|Das Schweigen der Lämmer
thriller|1990|tmdb:j5w04XEuFv85N3RIovXBJIHxjSb.jpg|Twin Peaks
war|1979|plex:9/gracenote/979088d739b462c2eee0953cb0c9be0c.jpg|Apocalypse Now
war|1998|plex:2/gracenote/2ff97a595b3c5e1ba4a23ff36761cfd6.jpg|Saving Private Ryan|Der Soldat James Ryan
war|1981|plex:4/gracenote/4cda577eaa5f51fd414f747f93afad08.jpg|Das Boot
war|2001|tmdb:2yDV0xLyqW88dn5qE7YCRnoYmfy.jpg|Band of Brothers
western|1966|plex:9/gracenote/934bb49278e9dafac7fd41c7691f2b0e.jpg|The Good, the Bad and the Ugly|Zwei glorreiche Halunken
western|1959|tmdb:61OxoiBHvGFOB4gufYfypHyCbI4.jpg|Bonanza
western|2004|tmdb:bUHBGci3KPphBC41ARqMZVQ4xro.jpg|Deadwood
"""

    private const val AWARDS = """
academy-awards|1959|plex:4/gracenote/4155ef04eeaf3588c3bf33686e9d9533.jpg|Ben-Hur
academy-awards|2003|plex:c/gracenote/cd2dfd47ee2ff42a5b84646574e316b9.jpg|The Lord of the Rings: The Return of the King|Der Herr der Ringe – Die Rückkehr des Königs
academy-awards|2000|plex:5/gracenote/5cc713ca1cb65ecc5e8d4943cf0ab9e1.jpg|Gladiator
bafta|2010|plex:6/gracenote/63667bb26fab9af20302bd0310ce3067.jpg|The King's Speech|The King’s Speech – Die Rede des Königs
bafta|2019|plex:c/gracenote/c5c7ddeb2167b3e839e1ad682d26cd03.jpg|1917
bafta|2019|tmdb:900tHlUYUkp7Ol04XFSoAaEIXcT.jpg|Chernobyl
berlin|1957|plex:9/gracenote/9ad787e69689098d1b3904aaa8158a45.jpg|12 Angry Men|Die zwölf Geschworenen
berlin|1988|plex:0/gracenote/04792772a166d068afc864f8f223ba62.jpg|Rain Man
berlin|1998|plex:1/gracenote/128b75c0cbfc4e1bc26283c16144305c.jpg|The Thin Red Line|Der schmale Grat
cannes|1976|plex:6/gracenote/6a0e38f08edf2ef7166fdc64862289e9.jpg|Taxi Driver
cannes|2019|plex:c/gracenote/ce6f1741bd48b21dc853ab5518541506.jpg|Parasite
cannes|2002|plex:1/gracenote/149db30eddf9d519336372ecf98ddfec.jpg|The Pianist|Der Pianist
emmys|2008|tmdb:tsRy63Mu5cu8etL1X7ZLyf7UP1M.jpg|Breaking Bad
emmys|2011|tmdb:zZqpAXxVSBtxV9qPBcscfXBcL2w.jpg|Game of Thrones
emmys|2018|tmdb:bcdUYUFk8GdpZJPiSAas9UeocLH.jpg|Succession
golden-globes|1962|plex:e/gracenote/eff6e857fc51a82230ec6ced42d9b0d1.jpg|Lawrence of Arabia|Lawrence von Arabien
golden-globes|2016|plex:4/gracenote/4f720ec65a9d14212d68c9f7c4bb25cc.jpg|La La Land
golden-globes|1993|tmdb:w00lfexrsOeR25dO4hsWhbcUnmD.jpg|The X-Files|Akte X
independent-spirit|2010|plex:4/gracenote/49bad5ef12b8482797dfb9b38c4d5381.jpg|Black Swan
independent-spirit|2006|plex:d/gracenote/da86dbe575e1fd47a6daa4cd6f2b2bc5.jpg|Little Miss Sunshine
independent-spirit|2016|plex:c/gracenote/c1de0c01362aa39b2c410663110c12fa.jpg|Moonlight
sxsw|2019|plex:4/gracenote/4efbad8b058dad66749bfad8c9119717.jpg|The Peanut Butter Falcon
sxsw|2018|plex:b/gracenote/b9ebd7d192ca273475e3ed5d34607d44.jpg|Thunder Road|Der Chaos-Cop
saturn|1979|plex:3/gracenote/3fe3b4279307b579ee73b687c0a7b0a8.jpg|Alien
saturn|1985|plex:d/gracenote/dc6be8ceb098b8e14a708786ea071c6e.jpg|Back to the Future|Zurück in die Zukunft
saturn|2004|tmdb:yUOFocKDW7MCC5isx4FK8A68QFp.jpg|Lost
sundance|1984|plex:9/gracenote/9cd0ade2bd8b4d3d3b57a373de26747a.jpg|Blood Simple|Blood Simple – Eine mörderische Nacht
sundance|2014|plex:6/gracenote/6d99d5edbfb96e862207ef9bbc1c30c7.jpg|Whiplash
sundance|2021|plex:d/gracenote/df0bb8fab0a48c3661cec1a7618e623e.jpg|CODA
sundance|2010|plex:c/gracenote/c170ca9cc60fca5f10e0efce584ba5b7.jpg|Winter's Bone
toronto|1987|plex:9/gracenote/9a60280cd6dc684f6836c7459959a04c.jpg|The Princess Bride|Die Braut des Prinzen
toronto|2001|plex:3/gracenote/318201f41145f6b03f694b40cf177777.jpg|Amélie|Die fabelhafte Welt der Amélie
toronto|2019|plex:9/gracenote/92ad7725376fef0e6cbd8263fd651a05.jpg|Jojo Rabbit
venice|1950|plex:6/gracenote/67a4ab774b52b4bf253c40044da95030.jpg|Rashomon
venice|2017|plex:8/gracenote/82bbbf47fd081234d5a2273cbe1d1172.jpg|The Shape of Water|Shape of Water – Das Flüstern des Wassers
venice|2005|plex:9/gracenote/937eb758317976a0d2371d706ad9c1e6.jpg|Brokeback Mountain
"""

    private const val DECADES = """
2020|2021|plex:4/gracenote/4e6cbb4ed793f3afa9add250e54a302a.jpg|Dune
2020|2023|plex:4/gracenote/492bbea65b827affdcc6930a918f46e6.jpg|Barbie
2020|2020|tmdb:ktZaQ4FEmKpRgetiBooZETYQbmQ.jpg|The Queen's Gambit|Das Damengambit
2020|2023|plex:f/gracenote/f6ce1992d7c003ed27e0f4bca65f8a3d.jpg|Oppenheimer
2010|2010|plex:4/gracenote/49b6b0ee5379bf5c940b585fd8c02c04.jpg|Inception
2010|2012|plex:7/gracenote/775836d0553e3c7869c5185e918f9687.jpg|The Avengers
2010|2016|tmdb:56v2KjBlU4XaOv9rVYEQypROD7P.jpg|Stranger Things
2010|2014|plex:e/gracenote/e5c27cee06ad94a3eeb3555659937550.jpg|Interstellar
2000|2001|plex:2/gracenote/26d44d9cfc9c2b4618353ecd851a6baa.jpg|Harry Potter and the Philosopher's Stone|Harry Potter und der Stein der Weisen
2000|2003|plex:4/gracenote/4c4ebeea71da622a582c69d516d9d73f.jpg|Pirates of the Caribbean: The Curse of the Black Pearl|Fluch der Karibik
2000|2004|tmdb:r0Q6eeN9L1ORL9QsV0Sg8ZV3vnv.jpg|House|Dr. House
1990|1993|plex:7/gracenote/787c36ee0c5330dd2930662f586278cb.jpg|Jurassic Park
1990|1997|plex:d/gracenote/d275d36f9f9f37b8c5ce4846567294f7.jpg|Titanic
1990|1997|tmdb:lBmlLro9ZfY815ZXE5NKhYNxPRQ.jpg|Buffy the Vampire Slayer|Buffy – Im Bann der Dämonen
1980|1984|plex:5/gracenote/5d02536018d596125e95d7b9fa982199.jpg|Ghostbusters|Ghostbusters – Die Geisterjäger
1980|1981|plex:8/gracenote/83376f01a4845aa3258bcf34170e04e1.jpg|Raiders of the Lost Ark|Jäger des verlorenen Schatzes
1980|1984|tmdb:34hVpFBu4Un9rnBfmFn5Bj5eg4y.jpg|Miami Vice
1980|1986|tmdb:dBgxEkWe17R0AJDAvAhpeVELQx2.jpg|Top Gun
1970|1978|plex:e/gracenote/e8c06f9226efc2764b58b3b9e9b08564.jpg|Grease
1970|1975|plex:5/gracenote/5b6ead932b026dac9053bacdf96953ca.jpg|Jaws|Der weiße Hai
1970|1971|tmdb:d7cH4zt3xoqRQnLqYXMPOrUz5k3.jpg|Columbo
1960|1961|plex:c/gracenote/c6951ff9570966962ef59d5bded63c63.jpg|Breakfast at Tiffany's|Frühstück bei Tiffany
1960|1968|plex:8/gracenote/8b0a37b6ec44bfd77cfe613d562fbc3f.jpg|2001: A Space Odyssey|2001: Odyssee im Weltraum
1960|1966|tmdb:c4zV2ysi5Qlns4CPjRJj3hBGMSx.jpg|Batman
1960|1961|tmdb:dLN1UV9ty6tEmfnZc8J0ax5Jwp7.jpg|The Avengers|Mit Schirm, Charme und Melone
1950|1954|plex:a/gracenote/a9e36a7795339351bda62e0858029aa8.jpg|Rear Window|Das Fenster zum Hof
1950|1954|plex:7/gracenote/74fda2698273831a350e2238c5d2a62c.jpg|Godzilla
1950|1959|tmdb:6K61WKNcDZHaUN16xDVQcKDBRZo.jpg|The Twilight Zone
1940|1941|plex:1/gracenote/123c8d453b2608375262097d7a03fbb6.jpg|Citizen Kane
1940|1949|plex:e/gracenote/eff66398534f7b6b2b8b523a34aff507.jpg|The Third Man|Der dritte Mann
1940|1941|plex:2/gracenote/2ae67a6667f4b5af384596399f9b78c5.jpg|The Maltese Falcon|Die Spur des Falken
1930|1939|plex:4/gracenote/4bbd3b1ea0b50af922a8dc1b3d6dde26.jpg|The Wizard of Oz|Der Zauberer von Oz
1930|1931|plex:1/gracenote/18c4e5fa7c29aed77cb500e247c7c62c.jpg|M|M – Eine Stadt sucht einen Mörder
1930|1931|plex:0/gracenote/0793988cc62e53493df515096b834146.jpg|Frankenstein
1920|1927|plex:d/gracenote/d9a615a4e9501a99710a396690767ca6.jpg|Metropolis
1920|1922|plex:a/gracenote/a3af752df2d61be8397dda359fe70c6a.jpg|Nosferatu|Nosferatu – Eine Symphonie des Grauens
1920|1921|plex:b/gracenote/b8a6db79ef2195b13028c3ce8b8aacf4.jpg|The Kid|Der Vagabund und das Kind
1920|1923|plex:7/gracenote/7bda678fbe3b3da8efc206b7b84c8b35.jpg|Safety Last!|Ausgerechnet Wolkenkratzer!
"""

    /** The addresses' second to last part. */
    private val genreParts = setOf("categories", "genres")
    private const val AWARD_PART = "awards"
    private const val DECADE_PART = "decades"

    private val genres: Map<String, List<PlebzClassic>> by lazy { read(GENRES) }
    private val awards: Map<String, List<PlebzClassic>> by lazy { read(AWARDS) }
    private val decades: Map<String, List<PlebzClassic>> by lazy { read(DECADES) }

    private var visits = Random.nextInt(1_000)

    /** A new visit to Explore: every genre, award and decade shows its next classic ([of]). */
    fun nextVisit(): Int = visits++

    /** The classic [tile] shows on this [visit]; null for a tile that has none (a service, a genre unknown here). */
    fun of(tile: ExploreTile, visit: Int): PlebzClassic? = all(tile).let { classics ->
        // Each key starts elsewhere in its list, or one visit would show nothing but series, the next nothing but films.
        if (classics.isEmpty()) null else classics[(visit + classics.first().key.sumOf { it.code }).mod(classics.size)]
    }

    /** The pictures of the tiles beside [tile] in [tiles], to be loaded ahead. */
    fun beside(tile: ExploreTile, tiles: List<ExploreTile>, visit: Int): List<String> {
        val at = tiles.indexOfFirst { it.id == tile.id }
        return if (at < 0) emptyList() else listOfNotNull(tiles.getOrNull(at + 1), tiles.getOrNull(at - 1)).mapNotNull { of(it, visit)?.picture }
    }

    /** Every classic [tile] can show. */
    fun all(tile: ExploreTile): List<PlebzClassic> {
        val address = (tile.action as? ExploreTileAction.PlexSection)?.sectionKey?.substringBefore('?')?.trim('/')?.split('/') ?: return emptyList()
        if (address.size < 2) return emptyList()
        val key = address.last()
        return when (address[address.size - 2]) {
            in genreParts -> genres[key]
            AWARD_PART -> awards[key]
            DECADE_PART -> decades[key]
            else -> null
        }.orEmpty()
    }

    private fun read(lines: String): Map<String, List<PlebzClassic>> =
        lines.lineSequence().filter { it.isNotBlank() }.map { line ->
            val parts = line.split('|')
            val (host, file) = parts[2].split(':')
            val base = if (host == "tmdb") "https://image.tmdb.org/t/p/original/" else "https://metadata-static.plex.tv/"
            PlebzClassic(parts[0], parts[1].toInt(), base + file, parts[3], parts.getOrNull(4))
        }.groupBy { it.key }
}
