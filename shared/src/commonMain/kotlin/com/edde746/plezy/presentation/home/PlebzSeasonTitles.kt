package com.edde746.plezy.presentation.home

/**
 * Plebz: the titles each season's row draws on ([PlebzSeason]), picked by hand: well known and well liked, films and series.
 * One per line: `m` film or `s` series, year, IMDb number, TMDB id (or `-`), title, and the German title where it is
 * another. The ids are Wikidata's (CC0); the ids find a title on a server, the titles only point the search at it.
 */
internal object PlebzSeasonTitles {
    const val CHRISTMAS = """
m|1939|0032138|630|The Wizard of Oz|Der Zauberer von Oz
m|1940|0033045|20334|The Shop Around the Corner|Rendezvous nach Ladenschluß
m|1944|0036818|878|Die Feuerzangenbowle
m|1944|0037059|909|Meet Me in St. Louis
m|1946|0038650|1585|It's a Wonderful Life|Ist das Leben nicht schön?
m|1947|0039628|11881|Miracle on 34th Street|Das Wunder von Manhattan
m|1947|0039190|19490|The Bishop's Wife|Jede Frau braucht einen Engel
m|1951|0044008|13188|Scrooge|Charles Dickens — Eine Weihnachtsgeschichte
m|1954|0047673|13368|White Christmas|Weiße Weihnachten
m|1955|0048280|10340|Lady and the Tramp|Susi und Strolch
m|1955|0048624|457|Sissi
m|1955|0048014|54769|Three Men in the Snow|Drei Männer im Schnee
m|1955|0048801|5996|We're No Angels|Wir sind keine Engel
m|1956|0049762|458|Sissi – The Young Empress|Sissi – Die junge Kaiserin
m|1957|0050974|459|Sissi – Fateful Years of an Empress|Sissi – Schicksalsjahre einer Kaiserin
m|1960|0053604|284|The Apartment|Das Appartement
m|1965|0059026|13187|A Charlie Brown Christmas|Die Peanuts – Fröhliche Weihnachten
m|1966|0060345|13377|How the Grinch Stole Christmas!|Die gestohlenen Weihnachtsgeschenke
m|1971|0067047|11945|Emil i Lönneberga|Immer dieser Michel 1. – Michel in der Suppenschüssel
m|1973|0070832|8703|Three Wishes for Cinderella|Drei Haselnüsse für Aschenbrödel
m|1980|0081062|38602|Little Lord Fauntleroy|Der kleine Lord
m|1982|0084237|10150|The Last Unicorn|Das letzte Einhorn
m|1982|0084701|13396|The Snowman|Der Schneemann
m|1983|0085334|850|A Christmas Story|Fröhliche Weihnachten
m|1983|0085936|14813|Mickey's Christmas Carol|Mickys Weihnachtserzählung
m|1983|0086465|1621|Trading Places|Die Glücksritter
m|1984|0087363|927|Gremlins|Gremlins – Kleine Monster
m|1984|0088323|34584|The NeverEnding Story|Die unendliche Geschichte
m|1985|0089961|13764|Santa Claus: The Movie|Santa Claus
m|1986|0090610|21394|The Children of Noisy Village|Wir Kinder aus Bullerbü
m|1987|0093409|941|Lethal Weapon|Lethal Weapon – Zwei stahlharte Profis
m|1988|0095016|562|Die Hard|Stirb langsam
m|1988|0096061|9647|Scrooged|Die Geister, die ich rief …
m|1989|0097958|5825|National Lampoon's Christmas Vacation|Schöne Bescherung
m|1989|0098635|639|When Harry Met Sally...|Harry und Sally
m|1990|0099423|1573|Die Hard 2|Stirb langsam 2
m|1990|0099487|162|Edward Scissorhands|Edward mit den Scherenhänden
m|1990|0099700|928|Gremlins 2: The New Batch|Gremlins 2 – Die Rückkehr der kleinen Monster
m|1990|0099785|771|Home Alone|Kevin – Allein zu Haus
m|1991|0102057|879|Hook
m|1992|0103776|364|Batman Returns|Batmans Rückkehr
m|1992|0104431|772|Home Alone 2: Lost in New York|Kevin – Allein in New York
m|1992|0104940|10437|The Muppet Christmas Carol|Die Muppets Weihnachtsgeschichte
m|1993|0108160|858|Sleepless in Seattle|Schlaflos in Seattle
m|1993|0107688|9479|The Nightmare Before Christmas|Nightmare Before Christmas
m|1994|0110367|9587|Little Women|Betty und ihre Schwestern
m|1994|0110527|10510|Miracle on 34th Street|Das Wunder von Manhattan
m|1994|0111070|11395|The Santa Clause|Santa Clause – Eine schöne Bescherung
m|1995|0114924|2064|While You Were Sleeping|Während Du schliefst
m|1996|0116705|9279|Jingle All the Way|Versprochen ist versprochen
m|1996|0116908|11412|The Long Kiss Goodnight|Tödliche Weihnachten
m|1997|0118692|13313|Beauty and the Beast: The Enchanted Christmas|Die Schöne und das Biest: Weihnachtszauber
m|1998|0128853|9489|You've Got Mail|E-m@il für Dich
m|1999|0238414|15400|Mickey's Once Upon a Christmas|Mickys fröhliche Weihnachten
m|2000|0170016|8871|How the Grinch Stole Christmas|Der Grinch
m|2000|0218967|5994|The Family Man|Family Man
m|2001|0243155|634|Bridget Jones's Diary|Bridget Jones – Schokolade zum Frühstück
m|2001|0241527|671|Harry Potter and the Philosopher's Stone|Harry Potter und der Stein der Weisen
m|2001|0240890|9778|Serendipity|Weil es Dich gibt
m|2002|0276751|245|About a Boy|About a Boy oder: Der Tag der toten Ente
m|2002|0264464|640|Catch Me If You Can
m|2002|0295297|672|Harry Potter and the Chamber of Secrets|Harry Potter und die Kammer des Schreckens
m|2002|0304669|9021|The Santa Clause 2|Santa Clause 2 – Eine noch schönere Bescherung
m|2003|0307987|10147|Bad Santa
m|2003|0319343|10719|Elf|Buddy – Der Weihnachtself
m|2003|0314331|508|Love Actually|Tatsächlich… Liebe
m|2003|0388473|13398|Tokyo Godfathers
m|2004|0304141|673|Harry Potter and the Prisoner of Azkaban|Harry Potter und der Gefangene von Askaban
m|2004|0338348|5255|The Polar Express|Der Polarexpress
m|2005|0330373|674|Harry Potter and the Goblet of Fire|Harry Potter und der Feuerkelch
m|2005|0424205|11661|Joyeux Noël|Merry Christmas
m|2005|0373469|5236|Kiss Kiss Bang Bang|Kiss Kiss, Bang Bang
m|2005|0363771|411|The Chronicles of Narnia: The Lion, the Witch and the Wardrobe|Die Chroniken von Narnia: Der König von Narnia
m|2005|0356680|9043|The Family Stone|Die Familie Stone – Verloben verboten!
m|2006|0457939|1581|The Holiday|Liebe braucht keine Ferien
m|2006|0452681|13767|The Santa Clause 3: The Escape Clause|Santa Clause 3 – Eine frostige Bescherung
m|2007|0486583|5375|Fred Claus|Die Gebrüder Weihnachtsmann
m|2007|0373889|675|Harry Potter and the Order of the Phoenix|Harry Potter und der Orden des Phönix
m|2007|0897387|13394|Shrek the Halls|Shrek – Oh du Shrekliche
m|2008|0369436|12193|Four Christmases|Mein Schatz, unsere Familie und ich
m|2008|0780536|8321|In Bruges|Brügge sehen… und sterben?
m|2009|1067106|17979|A Christmas Carol|Disneys Eine Weihnachtsgeschichte
m|2009|0417741|767|Harry Potter and the Half-Blood Prince|Harry Potter und der Halbblutprinz
m|2009|1242447|49522|Nativity!|Der Weihnachtsmuffel
m|2009|1474311|26809|Prep & Landing
m|2010|0926084|12444|Harry Potter and the Deathly Hallows – Part 1|Harry Potter und die Heiligtümer des Todes – Teil 1
m|2010|1401143|48395|Rare Exports: A Christmas Tale|Rare Exports
m|2011|1430607|51052|Arthur Christmas|Arthur Weihnachtsmann
m|2011|1201607|12445|Harry Potter and the Deathly Hallows – Part 2|Harry Potter und die Heiligtümer des Todes – Teil 2
m|2011|2100546|79218|Ice Age: A Mammoth Christmas|Ice Age – Eine coole Bescherung
m|2011|1794725|141476|When Santa Fell to Earth|Als der Weihnachtsmann vom Himmel fiel
m|2013|2294629|109445|Frozen|Die Eiskönigin – Völlig unverfroren
m|2013|1300854|68721|Iron Man 3
m|2014|1109624|116149|Paddington
m|2015|2402927|258480|Carol
m|2015|3850590|287903|Krampus
m|2015|3530002|296100|The Night Before|Die Highligen Drei Könige
m|2016|1711525|384682|Office Christmas Party
m|2017|6359956|431530|A Bad Moms Christmas|Bad Moms 2
m|2017|7608418|483104|A Christmas Prince
m|2017|5657846|419680|Daddy's Home 2|Daddy’s Home 2 – Mehr Väter, mehr Probleme!
m|2017|5452780|460793|Olaf's Frozen Adventure|Die Eiskönigin – Olaf taut auf
m|2017|4468740|346648|Paddington 2
m|2017|6225520|450322|The Man Who Invented Christmas|Charles Dickens: Der Mann, der Weihnachten erfand
m|2018|2990140|527435|The Christmas Chronicles
m|2018|2709692|360920|The Grinch|Der Grinch
m|2018|5523010|426543|The Nutcracker and the Four Realms|Der Nussknacker und die vier Reiche
m|2018|8954732|556803|The Princess Switch|Prinzessinnentausch
m|2019|4520988|330457|Frozen II|Die Eiskönigin II
m|2019|4729430|508965|Klaus
m|2019|8623904|549053|Last Christmas
m|2019|1950235|295151|Let It Snow|Tage wie diese
m|2019|3281548|331482|Little Women
m|2019|5097410|454467|Noelle
m|2020|8522006|520172|Happiest Season
m|2020|7736496|622855|Jingle Jangle: A Christmas Journey|Jingle Jangle Journey: Abenteuerliche Weihnachten!
m|2020|11057644|654028|The Christmas Chronicles 2|The Christmas Chronicles: Teil zwei
m|2021|11540284|802217|8-Bit Christmas|Weihnachtsjagd: Das Fest der Spiele
m|2021|10187208|615666|A Boy Called Christmas|Ein Junge namens Weihnacht
m|2021|14315756|810873|Single All the Way
m|2022|10999120|632856|Spirited
m|2022|13623136|774752|The Guardians of the Galaxy Holiday Special
m|2022|12003946|899112|Violent Night
m|2023|21328106|1022964|Candy Cane Lane
m|2023|14849194|840430|The Holdovers
m|2024|21382296|1005331|Carry-On
m|2024|32359447|1290287|Hot Frosty
m|2024|31022050|1234811|Our Little Secret
m|2024|14948432|845781|Red One|Red One – Alarmstufe Weihnachten
m|2024|14855468|645757|That Christmas|Ein klitzekleines Weihnachtswunder
m|2024|2347285|1206617|The Best Christmas Pageant Ever
m|2025|31998881|1261825|Oh. What. Fun.
s|1971|0066709|69490|The Seawolf|Der Seewolf
s|1974|0201380|40903|Emil i Lönneberga|Michel aus Lönneberga
s|1979|0276726|40684|Die rote Zora und ihre Bande
s|1979|0081947|8744|Timm Thaler
s|1981|0081929|41987|Silas
s|1982|0081879|6902|Jack Holborn
s|1983|0085062|40673|Nesthäkchen
s|1984|0088590|7814|Patrik Pacard
s|1985|0122358|40944|Oliver Maass
s|1987|0312089|40665|Anna
s|1997|0302145|13407|The Secret World of Santa Claus|Weihnachtsmann & Co. KG
s|2019|7686464|321777|A Christmas Carol
s|2019|11243536|95465|Holiday Secrets|Zeit der Geheimnisse
s|2019|10069398|95612|Home for Christmas|Weihnachten zu Hause
s|2019|9770286|94587|Merry Happy Whatever
s|2020|1758589|111625|Dash & Lily
s|2021|10160804|88329|Hawkeye
s|2022|15700830|210532|A Storm for Christmas|Ein Sturm zu Weihnachten
s|2022|17047510|155631|The Santa Clauses|Santa Clause: Die Serie
s|2024|27995113|225385|Black Doves
s|2025|35047134|279601|Man vs. Baby
s|2026|13918446|224377|Harry Potter
"""

    const val HALLOWEEN = """
m|1922|0013442|653|Nosferatu|Nosferatu – Eine Symphonie des Grauens
m|1960|0054215|539|Psycho
m|1963|0056869|571|The Birds|Die Vögel
m|1966|0060550|13353|It's the Great Pumpkin, Charlie Brown|Der große Kürbis
m|1967|0061655|3053|The Fearless Vampire Killers|Tanz der Vampire
m|1968|0063350|10331|Night of the Living Dead|Die Nacht der lebenden Toten
m|1968|0063522|805|Rosemary's Baby|Rosemaries Baby
m|1973|0070047|9552|The Exorcist|Der Exorzist
m|1974|0072271|30497|The Texas Chain Saw Massacre|Blutgericht in Texas
m|1974|0072431|3034|Young Frankenstein|Frankenstein Junior
m|1975|0073629|36685|The Rocky Horror Picture Show
m|1976|0074285|7340|Carrie|Carrie – Des Satans jüngste Tochter
m|1976|0075005|794|The Omen|Das Omen
m|1977|0076786|11906|Suspiria
m|1978|0077402|923|Dawn of the Dead|Zombie
m|1978|0077651|948|Halloween|Halloween – Die Nacht des Grauens
m|1979|0078748|348|Alien|Alien – Das unheimliche Wesen aus einer fremden Welt
m|1980|0080761|4488|Friday the 13th|Freitag der 13.
m|1980|0081505|694|The Shining|Shining
m|1981|0082010|814|An American Werewolf in London|American Werewolf
m|1981|0083907|764|The Evil Dead|Tanz der Teufel
m|1982|0084516|609|Poltergeist
m|1982|0084787|1091|The Thing|Das Ding aus einer anderen Welt
m|1984|0087800|377|A Nightmare on Elm Street|Nightmare – Mörderische Träume
m|1984|0087332|620|Ghostbusters|Ghostbusters – Die Geisterjäger
m|1986|0091064|9426|The Fly|Die Fliege
m|1987|0092991|765|Evil Dead II|Tanz der Teufel II – Jetzt wird noch mehr getanzt
m|1987|0093177|9003|Hellraiser|Hellraiser – Das Tor zur Hölle
m|1987|0093437|1547|The Lost Boys
m|1988|0094721|4011|Beetlejuice
m|1988|0094862|10585|Child's Play|Chucky – Die Mörderpuppe
m|1989|0098084|8913|Pet Sematary|Friedhof der Kuscheltiere
m|1990|0100157|1700|Misery
m|1991|0101272|2907|The Addams Family|Addams Family
m|1991|0102926|274|The Silence of the Lambs|Das Schweigen der Lämmer
m|1992|0103874|6114|Bram Stoker's Dracula|Bram Stoker’s Dracula
m|1992|0103919|9529|Candyman|Candyman’s Fluch
m|1993|0106220|2758|Addams Family Values|Die Addams Family in verrückter Tradition
m|1993|0107120|10439|Hocus Pocus
m|1993|0107688|9479|The Nightmare Before Christmas|Nightmare Before Christmas
m|1994|0110148|628|Interview with the Vampire|Interview mit einem Vampir
m|1995|0112642|8839|Casper
m|1996|0117571|4232|Scream|Scream – Schrei!
m|1996|0115963|9100|The Craft|Der Hexenclub
m|1997|0119345|3597|I Know What You Did Last Summer|Ich weiß, was du letzten Sommer getan hast
m|1998|0120791|6435|Practical Magic|Zauberhafte Schwestern
m|1999|0162661|2668|Sleepy Hollow
m|1999|0185937|2667|The Blair Witch Project|Blair Witch Project
m|1999|0167404|745|The Sixth Sense
m|2000|0192255|24100|The Little Vampire|Der kleine Vampir
m|2001|0198781|585|Monsters, Inc.|Die Monster AG
m|2001|0230600|1933|The Others
m|2002|0289043|170|28 Days Later
m|2002|0298130|565|The Ring|Ring
m|2004|0387564|176|Saw
m|2004|0365748|747|Shaun of the Dead
m|2005|0121164|3933|Corpse Bride|Corpse Bride – Hochzeit mit einer Leiche
m|2005|0435625|9392|The Descent|The Descent – Abgrund des Grauens
m|2005|0312004|533|Wallace & Gromit: The Curse of the Were-Rabbit|Wallace & Gromit – Auf der Jagd nach dem Riesenkaninchen
m|2006|0385880|9297|Monster House
m|2007|1179904|23827|Paranormal Activity
m|2007|1038988|8329|REC
m|2008|1139797|13310|Let the Right One In|So finster die Nacht
m|2009|0327597|14836|Coraline
m|2009|1156398|19908|Zombieland
m|2010|1591095|49018|Insidious
m|2011|1259521|22970|The Cabin in the Woods
m|2012|1142977|62214|Frankenweenie
m|2012|0837562|76492|Hotel Transylvania|Hotel Transsilvanien
m|2012|1623288|77174|ParaNorman
m|2012|1922777|82507|Sinister
m|2013|1457767|138843|The Conjuring|Conjuring – Die Heimsuchung
m|2013|2186566|235044|The Little Ghost|Das kleine Gespenst
m|2014|3235888|270303|It Follows
m|2014|2321549|242224|The Babadook|Der Babadook
m|2014|3416742|246741|What We Do in the Shadows|5 Zimmer Küche Sarg
m|2015|1051904|257445|Goosebumps|Gänsehaut
m|2015|4263482|310131|The Witch
m|2016|4160708|300669|Don't Breathe|Don’t Breathe
m|2016|3065204|259693|The Conjuring 2|Conjuring 2
m|2016|5700672|396535|Train to Busan
m|2017|2380307|354912|Coco|Coco – Lebendiger als das Leben!
m|2017|5052448|419430|Get Out
m|2017|1396484|346364|It|Es
m|2018|6644200|447332|A Quiet Place
m|2018|1502407|424139|Halloween
m|2018|7784604|493922|Hereditary|Hereditary – Das Vermächtnis
m|2018|6153538|425194|The Little Witch|Die kleine Hexe
m|2019|5606664|501170|Doctor Sleep|Doctor Sleeps Erwachen
m|2019|7349950|474350|It Chapter Two|Es Kapitel 2
m|2019|8772262|530385|Midsommar
m|2019|7798634|567609|Ready or Not|Ready or Not – Auf die Plätze, fertig, tot
m|2019|3387520|417384|Scary Stories to Tell in the Dark
m|2019|6857112|458723|Us|Wir
m|2020|1051906|570670|The Invisible Man|Der Unsichtbare
m|2021|7144666|756999|The Black Phone
m|2022|15791034|913290|Barbarian
m|2022|8760708|536554|M3GAN
m|2022|10954984|762504|Nope
m|2022|18925334|949423|Pearl
m|2022|11245972|646385|Scream
m|2022|15474916|882598|Smile|Smile – Siehst du es auch?
m|2022|10638522|1008042|Talk to Me
m|2022|13560574|760104|X
m|2023|13345606|713704|Evil Dead Rise
m|2024|2049403|917496|Beetlejuice Beetlejuice|Beetlejuice 2
m|2024|28015403|1138194|Heretic
m|2024|23468450|1226578|Longlegs
m|2024|5040012|426063|Nosferatu|Nosferatu – Der Untote
m|2024|29268110|1100782|Smile 2|Smile 2 – Siehst du es auch?
m|2024|17526714|933260|The Substance
m|2025|10548174|1100988|28 Years Later
m|2025|32246771|1151031|Bring Her Back
m|2025|9619824|574475|Final Destination Bloodlines|Final Destination: Bloodlines
m|2025|1312221|1062722|Frankenstein
m|2025|31193180|1233413|Sinners|Blood & Sinners
m|2025|22898462|1038392|The Conjuring: Last Rites|Conjuring 4: Das letzte Kapitel
m|2025|26581740|1078605|Weapons
s|1964|0057729|14009|The Addams Family|Addams Family
s|1989|0096708|2391|Tales from the Crypt|Geschichten aus der Gruft
s|1990|0098936|1920|Twin Peaks
s|1993|0106179|4087|The X-Files|Akte X – Die unheimlichen Fälle des FBI
s|1995|0111987|5835|Goosebumps|Gänsehaut – Die Stunde der Geister
s|1997|0118276|95|Buffy the Vampire Slayer|Buffy – Im Bann der Dämonen
s|2005|0460681|1622|Supernatural
s|2010|1520211|1402|The Walking Dead
s|2011|1844624|1413|American Horror Story
s|2013|2188671|46786|Bates Motel
s|2013|2243973|40008|Hannibal
s|2014|2628232|54671|Penny Dreadful
s|2015|4189022|62264|Ash vs Evil Dead
s|2016|4574334|66732|Stranger Things
s|2018|6548228|71116|Castle Rock
s|2018|7569592|79242|Chilling Adventures of Sabrina
s|2018|6763664|72844|The Haunting of Hill House|Spuk in Hill House
s|2019|10875696|92916|Marianne
s|2019|7908628|83631|What We Do in the Shadows
s|2020|9139220|86850|Dracula
s|2020|10970552|109958|The Haunting of Bly Manor|Spuk in Bly Manor
s|2021|8388390|90462|Chucky
s|2021|10574558|97400|Midnight Mass
s|2021|11041332|117488|Yellowjackets
s|2022|9813792|124364|From
s|2022|3960394|128098|Interview with the Vampire
s|2022|13443470|119051|Wednesday
s|2023|15567174|157065|The Fall of the House of Usher|Der Untergang des Hauses Usher
s|2024|15571732|138501|Agatha All Along
s|2025|19244304|200875|It: Welcome to Derry|Welcome to Derry
"""

    const val VALENTINE = """
m|1939|0031381|770|Gone with the Wind|Vom Winde verweht
m|1942|0034583|289|Casablanca
m|1953|0046250|804|Roman Holiday|Ein Herz und eine Krone
m|1954|0047437|6620|Sabrina
m|1955|0048280|10340|Lady and the Tramp|Susi und Strolch
m|1961|0054698|164|Breakfast at Tiffany's|Frühstück bei Tiffany
m|1961|0055614|1725|West Side Story
m|1965|0059113|907|Doctor Zhivago|Doktor Schiwago
m|1970|0066011|9062|Love Story
m|1971|0067185|343|Harold and Maude|Harold und Maude
m|1977|0075686|703|Annie Hall|Der Stadtneurotiker
m|1978|0077631|621|Grease
m|1982|0084434|2623|An Officer and a Gentleman|Ein Offizier und Gentleman
m|1985|0089755|606|Out of Africa|Jenseits von Afrika
m|1987|0092890|88|Dirty Dancing
m|1987|0093565|2039|Moonstruck|Mondsüchtig
m|1987|0093779|2493|The Princess Bride|Die Braut des Prinzen
m|1989|0098635|639|When Harry Met Sally...|Harry und Sally
m|1990|0099653|251|Ghost|Ghost – Nachricht von Sam
m|1990|0105196|360731|Pretty Woman
m|1991|0101414|10020|Beauty and the Beast|Die Schöne und das Biest
m|1992|0103855|619|The Bodyguard|Bodyguard
m|1993|0108160|858|Sleepless in Seattle|Schlaflos in Seattle
m|1994|0109831|712|Four Weddings and a Funeral|Vier Hochzeiten und ein Todesfall
m|1995|0112471|76|Before Sunrise
m|1995|0114388|4584|Sense and Sensibility|Sinn und Sinnlichkeit
m|1995|0112579|688|The Bridges of Madison County|Die Brücken am Fluß
m|1996|0116695|9390|Jerry Maguire|Jerry Maguire – Spiel des Lebens
m|1996|0117509|454|Romeo + Juliet|William Shakespeares Romeo + Julia
m|1996|0116209|409|The English Patient|Der englische Patient
m|1997|0119822|2898|As Good as It Gets|Besser geht’s nicht
m|1997|0119738|8874|My Best Friend's Wedding|Die Hochzeit meines besten Freundes
m|1997|0120338|597|Titanic
m|1998|0120632|795|City of Angels|Stadt der Engel
m|1998|0138097|1934|Shakespeare in Love
m|1998|0128853|9489|You've Got Mail|E-m@il für Dich
m|1999|0147800|4951|10 Things I Hate About You|10 Dinge, die ich an Dir hasse
m|1999|0125439|509|Notting Hill
m|1999|0163187|4806|Runaway Bride|Die Braut, die sich nicht traut
m|2001|0211915|194|Amélie|Die fabelhafte Welt der Amélie
m|2001|0243155|634|Bridget Jones's Diary|Bridget Jones – Schokolade zum Frühstück
m|2001|0203009|824|Moulin Rouge!|Moulin Rouge
m|2002|0281358|10229|A Walk to Remember|Nur mit dir
m|2003|0251127|9919|How to Lose a Guy in 10 Days|Wie werde ich ihn los – in 10 Tagen?
m|2003|0335266|153|Lost in Translation
m|2004|0343660|1824|50 First Dates|50 erste Dates
m|2004|0381681|80|Before Sunset
m|2004|0338013|38|Eternal Sunshine of the Spotless Mind|Vergiss mein nicht!
m|2004|0332280|11036|The Notebook|Wie ein einziger Tag
m|2005|0388795|142|Brokeback Mountain
m|2005|0414387|4348|Pride & Prejudice|Stolz und Vorurteil
m|2007|0783233|4347|Atonement|Abbitte
m|2007|0960790|6076|Keinohrhasen
m|2007|0431308|6023|P.S. I Love You|P.S. Ich liebe Dich
m|2008|1010048|12405|Slumdog Millionaire|Slumdog Millionär
m|2008|1099212|8966|Twilight|Twilight – Bis(s) zum Morgengrauen
m|2008|0910970|10681|WALL·E|WALL·E – Der Letzte räumt die Erde auf
m|2009|1022603|19913|(500) Days of Summer
m|2009|1041829|18240|The Proposal|Selbst ist die Braut
m|2011|1570728|50646|Crazy, Stupid, Love.
m|2011|1632708|50544|Friends with Benefits|Freunde mit gewissen Vorzügen
m|2011|1605783|59436|Midnight in Paris
m|2012|1045658|82693|Silver Linings Playbook|Silver Linings
m|2013|2194499|122906|About Time|Alles eine Frage der Zeit
m|2013|1798709|152601|Her
m|2014|1638002|200727|Love, Rosie|Love, Rosie – Für immer vielleicht
m|2014|2582846|222935|The Fault in Our Stars|Das Schicksal ist ein mieser Verräter
m|2016|3783958|313369|La La Land
m|2016|2674426|296096|Me Before You|Ein ganzes halbes Jahr
m|2017|5726616|398818|Call Me by Your Name
m|2017|5462602|416477|The Big Sick
m|2017|5580390|399055|The Shape of Water|Shape of Water – Das Flüstern des Wassers
m|2018|1517451|332562|A Star Is Born
m|2018|3104988|455207|Crazy Rich Asians|Crazy Rich
m|2018|3846674|466282|To All the Boys I've Loved Before|To All the Boys I’ve Loved Before
m|2019|8613070|531428|Portrait of a Lady on Fire|Porträt einer jungen Frau in Flammen
m|2020|9484998|587792|Palm Springs
m|2021|10370710|660120|The Worst Person in the World|Der schlimmste Mensch der Welt
m|2023|26047818|1072790|Anyone but You|Wo die Lüge hinfällt
m|2023|13238346|666277|Past Lives|Past Lives – In einem anderen Leben
m|2023|10172266|930094|Red, White & Royal Blue
m|2024|10655524|1079091|It Ends with Us|Nur noch ein einziges Mal
m|2024|9466114|843527|The Idea of You|Als du mich sahst
m|2024|27131358|1100099|We Live in Time
m|2025|32063050|1272149|Bridget Jones: Mad About the Boy|Bridget Jones – Verrückt nach ihm
m|2025|30253473|1136867|Materialists|Was ist Liebe wert – Materialists
s|1995|0112130|1457|Pride and Prejudice|Stolz und Vorurteil
s|1998|0159206|105|Sex and the City
s|2000|0238784|4586|Gilmore Girls
s|2005|0460649|1100|How I Met Your Mother
s|2006|0469009|5475|Türkisch für Anfänger
s|2014|3566726|61418|Jane the Virgin
s|2014|4051832|62668|Lovesick
s|2014|3006802|56570|Outlander
s|2015|4374208|61920|Catastrophe
s|2016|4061080|53606|Love
s|2019|8543390|91602|Modern Love
s|2019|9077530|88324|Virgin River
s|2020|8740790|91239|Bridgerton
s|2020|8962124|82596|Emily in Paris
s|2020|9059760|89905|Normal People
s|2021|10801368|93288|Starstruck
s|2022|10638036|124834|Heartstopper
s|2022|14016500|194766|The Summer I Turned Pretty|Der Sommer, als ich schön wurde
s|2023|14661396|196454|Queen Charlotte: A Bridgerton Story|Queen Charlotte: Eine Bridgerton-Geschichte
s|2023|21108774|213338|The Buccaneers
s|2024|27792190|250670|Maxton Hall — The World Between Us|Maxton Hall – Die Welt zwischen uns
s|2024|26933824|250923|Nobody Wants This
s|2024|16283804|240667|One Day|Zwei an einem Tag
s|2025|35495073|301507|Heated Rivalry
"""

    const val EASTER = """
m|1942|0034492|3170|Bambi
m|1948|0040308|29380|Easter Parade|Osterspaziergang
m|1949|0041838|29993|Samson and Delilah|Samson und Delilah
m|1951|0043274|12092|Alice in Wonderland|Alice im Wunderland
m|1951|0043949|11620|Quo Vadis|Quo vadis?
m|1953|0046247|29912|The Robe|Das Gewand
m|1956|0049833|6844|The Ten Commandments|Die zehn Gebote
m|1959|0052618|665|Ben-Hur|Ben Hur
m|1960|0054331|967|Spartacus
m|1961|0055774|24248|Barabbas
m|1961|0055047|36362|King of Kings|König der Könige
m|1964|0058715|24192|The Gospel According to St. Matthew|Das 1. Evangelium – Matthäus
m|1965|0059245|2428|The Greatest Story Ever Told|Die größte Geschichte aller Zeiten
m|1965|0059742|15121|The Sound of Music|Meine Lieder – meine Träume
m|1966|0060164|2525|The Bible: In the Beginning...|Die Bibel
m|1971|0067992|252|Willy Wonka & the Chocolate Factory|Charlie und die Schokoladenfabrik
m|1973|0070239|12545|Jesus Christ Superstar
m|1974|0071679|28550|It's the Easter Beagle, Charlie Brown|Es ist doch der Osterbeagle
m|1978|0078480|11837|Watership Down
m|1979|0079470|583|Monty Python's Life of Brian|Das Leben des Brian
m|1988|0095497|11051|The Last Temptation of Christ|Die letzte Versuchung Christi
m|1988|0096438|856|Who Framed Roger Rabbit|Falsches Spiel mit Roger Rabbit
m|1989|0098384|10860|Steel Magnolias|Magnolien aus Stahl
m|1995|0112431|9598|Babe|Ein Schweinchen namens Babe
m|1998|0120794|9837|The Prince of Egypt|Der Prinz von Ägypten
m|2000|0120630|7443|Chicken Run|Chicken Run – Hennen rennen
m|2000|0241303|392|Chocolat|Chocolat... ein kleiner Biss genügt
m|2004|0335345|615|The Passion of the Christ|Die Passion Christi
m|2005|0367594|118|Charlie and the Chocolate Factory|Charlie und die Schokoladenfabrik
m|2005|0312004|533|Wallace & Gromit: The Curse of the Were-Rabbit|Wallace & Gromit – Auf der Jagd nach dem Riesenkaninchen
m|2011|1411704|50359|Hop|Hop – Osterhase oder Superstar?
m|2012|1446192|81188|Rise of the Guardians|Die Hüter des Lichts
m|2014|1528100|147441|Exodus: Gods and Kings|Exodus: Götter und Könige
m|2014|1959490|86834|Noah
m|2016|5480340|387893|Ice Age: The Great Egg-Scapade|Ice Age – Jäger der verlorenen Eier
m|2016|3231054|335778|Risen|Auferstanden
m|2016|2709768|328111|The Secret Life of Pets|Pets
m|2016|2948356|269149|Zootopia|Zoomania
m|2017|5029776|425218|Rabbit School|Die Häschenschule – Jagd nach dem Goldenen Ei
m|2018|5360996|407439|Mary Magdalene|Maria Magdalena
m|2018|7388562|476968|Paul, Apostle of Christ|Paulus, der Apostel Christi
m|2018|5117670|381719|Peter Rabbit|Peter Hase
m|2021|8376234|522478|Peter Rabbit 2: The Runaway|Peter Hase 2 – Ein Hase macht sich vom Acker
m|2023|8337264|520758|Chicken Run: Dawn of the Nugget|Chicken Run: Operation Nugget
m|2023|6166392|787699|Wonka
m|2025|7967302|1181107|The King of Kings|Der König der Könige
m|2025|26443597|1084242|Zootopia 2|Zoomania 2
s|1977|0075520|19649|Jesus of Nazareth|Jesus von Nazareth
s|2005|0384766|1891|Rome|Rom
s|2012|2720144|63893|Peter Rabbit|Peter Hase
s|2013|2245988|43899|The Bible|Die Bibel
s|2015|4074084|62287|A.D.: The Bible Continues|A.D.: Rebellen und Märtyrer
s|2017|9471404|85077|The Chosen
s|2025|30955673|243881|House of David
"""

    const val FESTIVAL = """
m|1964|0058182|704|A Hard Day's Night|Yeah! Yeah! Yeah!
m|1967|0061589|135|Dont Look Back
m|1968|0064689|42632|Monterey Pop
m|1968|0063823|12105|Yellow Submarine
m|1970|0065780|132|Gimme Shelter
m|1970|0066580|9459|Woodstock
m|1972|0069090|25771|Pink Floyd: Live at Pompeii|Pink Floyd in Pompeji
m|1975|0073812|11326|Tommy
m|1976|0075244|40440|The Song Remains the Same
m|1977|0075617|14336|ABBA: The Movie|ABBA – Der Film
m|1977|0076666|11009|Saturday Night Fever
m|1978|0077838|13963|The Last Waltz
m|1979|0079261|10654|Hair
m|1979|0079766|10373|Quadrophenia
m|1980|0080716|3537|Fame|Fame – Der Weg zum Ruhm
m|1980|0080455|525|The Blues Brothers|Blues Brothers
m|1982|0084503|12104|Pink Floyd – The Wall
m|1983|0085549|535|Flashdance
m|1984|0087277|1788|Footloose
m|1984|0087957|13763|Purple Rain
m|1984|0088178|24128|Stop Making Sense
m|1984|0088258|11031|This Is Spinal Tap
m|1987|0093378|16620|La Bamba
m|1988|0096328|18161|U2: Rattle and Hum
m|1991|0101605|11663|The Commitments|Die Commitments
m|1991|0101761|10537|The Doors
m|1992|0105417|2005|Sister Act|Sister Act – Eine himmlische Karriere
m|1992|0105793|8872|Wayne's World|Wayne’s World
m|1993|0108551|15765|What's Love Got to Do with It|Tina – What’s Love Got to Do with It?
m|1996|0117887|9591|That Thing You Do!
m|1997|0118682|11526|Bandits
m|1997|0120094|16052|Selena|Selena – Ein amerikanischer Traum
m|1999|0186508|11779|Buena Vista Social Club
m|2000|0181875|786|Almost Famous|Almost Famous – Fast berühmt
m|2002|0298203|65|8 Mile
m|2003|0332379|1584|School of Rock
m|2004|0387412|11401|Metallica: Some Kind of Monster
m|2004|0350258|1677|Ray
m|2005|0358273|69|Walk the Line
m|2006|0954937|1442|Full Metal Village
m|2007|0421082|5708|Control
m|2007|0368794|3902|I'm Not There|I’m Not There
m|2007|0907657|5723|Once
m|2008|1157605|18094|Anvil! The Story of Anvil|Anvil! Die Geschichte einer Freundschaft
m|2008|0211946|30508|Berlin Calling
m|2008|1229360|22492|It Might Get Loud
m|2008|0795421|11631|Mamma Mia!
m|2008|0893382|7944|Shine a Light
m|2009|1127896|26320|Taking Woodstock
m|2009|1131729|18947|The Boat That Rocked|Radio Rock Revolution
m|2012|1183919|90125|Marley
m|2012|1981677|114150|Pitch Perfect
m|2012|2125608|84334|Searching for Sugar Man
m|2013|2396566|159014|20 Feet from Stardom
m|2013|1980929|198277|Begin Again|Can a Song Save Your Life?
m|2013|2042568|86829|Inside Llewyn Davis
m|2013|2172935|193613|Metallica: Through the Never|Metallica Through the Never
m|2013|2306745|157117|Sound City
m|2014|2582802|244786|Whiplash
m|2015|2870648|331781|Amy
m|2015|4229236|319075|Cobain: Montage of Heck
m|2015|1398426|277216|Straight Outta Compton
m|2015|4284010|318044|What Happened, Miss Simone?
m|2016|5213534|412924|Oasis: Supersonic
m|2016|3544112|369557|Sing Street
m|2016|2531318|391698|The Beatles: Eight Days a Week|The Beatles: Eight Days a Week – The Touring Years
m|2017|7291268|472424|Gaga: Five Foot Two
m|2017|5722116|436791|Rammstein: Paris
m|2018|1517451|332562|A Star Is Born
m|2018|1727824|424694|Bohemian Rhapsody
m|2019|8266310|534259|Blinded by the Light
m|2019|9412098|567860|Fyre
m|2019|10147546|593691|Homecoming: A Film by Beyoncé|Homecoming – Ein Film von Beyoncé
m|2019|2066051|504608|Rocketman
m|2019|0800325|327331|The Dirt|The Dirt: Sie wollten Sex, Drugs & Rock'n'Roll
m|2019|8079248|515195|Yesterday
m|2020|8580274|531454|Eurovision Song Contest: The Story of Fire Saga
m|2020|9181732|633172|Lindenberg! Mach dein Ding
m|2020|11388580|653567|Miss Americana
m|2021|11422728|-|Summer of Soul
m|2021|8399720|773736|Tina
m|2021|15004156|848562|Woodstock 99: Peace, Love, and Rage
m|2022|3704428|614934|Elvis
m|2022|9883832|957457|Moonage Daydream
m|2023|29354040|1185743|Renaissance: A Film by Beyoncé
m|2023|28814949|1160164|Taylor Swift: The Eras Tour
m|2024|11563598|661539|A Complete Unknown|Like A Complete Unknown
m|2024|21261712|998846|Back to Black
m|2024|14260836|799766|Better Man|Better Man – Die Robbie Williams Story
m|2024|8521778|802219|Bob Marley: One Love
m|2024|30796448|1226841|The Greatest Night in Pop
m|2025|10365912|857800|Becoming Led Zeppelin
m|2025|14205554|803796|KPop Demon Hunters
m|2025|20222166|975225|Spinal Tap II: The End Continues
m|2025|31923069|1230368|Springsteen: Deliver Me from Nowhere
s|2007|0863046|2742|Flight of the Conchords
s|2009|1327801|1417|Glee
s|2010|1279972|17967|Treme
s|2012|2281375|44549|Nashville
s|2014|3893538|60860|Foo Fighters: Sonic Highways|Sonic Highways
s|2016|4130418|67706|Hip-Hop Evolution|Hip Hop Evolution
s|2016|4592410|65345|The Get Down
s|2016|3186130|63535|Vinyl
s|2017|6958022|72141|The Defiant Ones
s|2019|9113406|90870|Wu-Tang: An American Saga
s|2021|14544732|124339|1971: The Year That Music Changed Everything
s|2021|13679628|127907|McCartney 3,2,1
s|2021|9735318|128876|The Beatles: Get Back
s|2021|14155414|125972|This Is Pop
s|2022|13823494|132159|Pistol
s|2022|21217912|206246|Trainwreck: Woodstock '99|Absolutes Fiasko: Woodstock '99
s|2023|8749198|95555|Daisy Jones & The Six
"""
}
