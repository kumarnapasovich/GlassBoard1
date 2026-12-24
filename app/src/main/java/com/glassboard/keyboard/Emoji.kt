package com.glassboard.keyboard

/**
 * Emoji panel categories, built from Unicode code point ranges so the full emoji
 * blocks are available without a huge hand-written list. Very new emoji may show
 * as boxes on older Android versions; the system font decides how each one looks.
 */
object Emoji {
    private fun cp(v: Int): String = String(Character.toChars(v))
    private fun r(from: Int, to: Int): List<String> = (from..to).map { cp(it) }
    private fun c(vararg codes: Int): List<String> = codes.map { cp(it) }
    private fun flag(cc: String): String = cp(0x1F1E6 + (cc[0] - 'A')) + cp(0x1F1E6 + (cc[1] - 'A'))
    private fun keycap(ch: Char): String = "$ch\uFE0F\u20E3"

    private val SMILEYS = r(0x1F600, 0x1F644) + r(0x1F910, 0x1F92F) + r(0x1F970, 0x1F97A) +
        c(0x1F9D0, 0x2639, 0x263A)

    private val PEOPLE = c(0x270A, 0x270B, 0x270C, 0x261D) + r(0x1F446, 0x1F450) +
        r(0x1F466, 0x1F478) + c(0x1F47C) + r(0x1F481, 0x1F483) + r(0x1F485, 0x1F487) +
        r(0x1F645, 0x1F64F) + r(0x1F9D1, 0x1F9DD) + r(0x1F9B0, 0x1F9B3) +
        c(0x1F440, 0x1F442, 0x1F443, 0x1F444, 0x1F445, 0x1F48B, 0x1F48F, 0x1F491, 0x1F4AA, 0x1F6B6, 0x1F3C3)

    private val ANIMALS = r(0x1F400, 0x1F43E) + r(0x1F980, 0x1F991) + r(0x1F9A4, 0x1F9A9) +
        r(0x1F9AA, 0x1F9AF)

    private val NATURE = r(0x1F331, 0x1F335) + r(0x1F337, 0x1F344) + c(0x1F490, 0x1F30D, 0x1F30E, 0x1F30F)

    private val FOOD = r(0x1F345, 0x1F37F) + r(0x1F950, 0x1F96F) + r(0x1F9C0, 0x1F9CA)

    private val ACTIVITIES = r(0x1F380, 0x1F393) + r(0x1F3A0, 0x1F3CA) + r(0x1F3CF, 0x1F3D3) +
        r(0x1F945, 0x1F94F)

    private val TRAVEL = r(0x1F300, 0x1F320) + r(0x1F3D4, 0x1F3DF) + r(0x1F3E0, 0x1F3F0) +
        r(0x1F5FB, 0x1F5FF) + r(0x1F680, 0x1F6C5) + r(0x1F6B2, 0x1F6BF) + r(0x1F6F4, 0x1F6F9)

    private val OBJECTS = r(0x1F4A0, 0x1F4FC) + r(0x1F50A, 0x1F53D) + r(0x1F9F0, 0x1F9FF) +
        c(0x231A, 0x231B, 0x23F0, 0x23F3, 0x2709, 0x270F, 0x2702)

    private val SYMBOLS = c(0x2764) + r(0x1F90D, 0x1F90F) + r(0x1F493, 0x1F49F) +
        c(0x1F9E1, 0x1F5A4, 0x1F4AF, 0x1F4A2, 0x1F4A5, 0x1F4AB, 0x1F4AC, 0x1F4AD, 0x1F4AE) +
        c(0x2705, 0x274C, 0x274E, 0x2753, 0x2754, 0x2755, 0x2757, 0x2795, 0x2796, 0x2797) +
        c(0x27B0, 0x27BF, 0x2B50, 0x2B55, 0x26A0, 0x26A1, 0x26D4, 0x26AA, 0x26AB) +
        c(0x2B06, 0x2B07, 0x2B05, 0x27A1, 0x2934, 0x2935, 0x23E9, 0x23EA, 0x23EB, 0x23EC) +
        c(0x23EF, 0x23F8, 0x23F9, 0x23FA, 0x25B6, 0x25C0, 0x2B1B, 0x2B1C, 0x25FC, 0x25FB) +
        r(0x1F534, 0x1F53D) + r(0x1F7E0, 0x1F7EB) + r(0x1F191, 0x1F19A) +
        c(0x1F201, 0x1F202, 0x1F21A, 0x1F22F, 0x1F232, 0x1F233, 0x1F234, 0x1F235, 0x1F236, 0x1F238) +
        c(0x1F239, 0x1F23A, 0x1F250, 0x1F251, 0x1F6AB, 0x1F6AD, 0x1F6AE, 0x1F6AF, 0x1F6B0, 0x1F6B1) +
        c(0x1F51E, 0x1F4F5, 0x1F51F, 0x1F522, 0x1F523, 0x1F524, 0x1F520, 0x1F521, 0x1F3A6) +
        listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "#", "*").map { keycap(it[0]) }

    private val FLAG_CODES = (
        "US RU GB DE FR ES IT PL UA BY KZ CN JP KR IN BR MX CA AU NL SE NO FI DK CH AT BE PT " +
            "GR TR IL AE SA EG ZA NG KE AR CL CO PE VE CZ SK HU RO BG RS HR SI BA MK AL LT LV EE " +
            "IE IS MT CY LU MD GE AM AZ UZ TJ KG TM MN TH VN ID MY SG PH PK BD LK NP IR IQ SY JO " +
            "LB MA DZ TN LY SD ET GH TZ UG CM CI SN NZ TW HK EU UN"
        ).split(" ")

    private val FLAGS = FLAG_CODES.map { flag(it) } + c(0x1F3C1, 0x1F6A9, 0x1F38C, 0x1F3F4)

    /** Keywords for search, one emoji per line: the emoji, then its words in Russian and English. */
    private val RAW = """
😀 улыбка смайл smile face happy
😃 радость smile happy
😄 радость smile happy
😁 улыбка grin
😂 смех ржу lol laugh joy
🤣 ржу rofl смех
😊 улыбка smile blush
😇 ангел angel
🙂 улыбка smile
🙃 перевернутый upside
😉 подмигивание wink
😍 любовь heart eyes love
🥰 любовь love hearts
😘 поцелуй kiss
😋 вкусно yum tasty
😛 язык tongue
😜 подмигивание tongue wink
🤪 безумный crazy
😎 крутой cool sunglasses
🤓 ботан nerd geek
🧐 монокль monocle
🤔 думать think hmm
🤨 подозрение suspicious
😐 нейтрально neutral
😶 молчу silent
🙄 закатывать eyes roll
😏 ухмылка smirk
😒 скука unamused
😞 грусть sad disappointed
😔 грусть pensive sad
😟 беспокойство worried
😕 растерян confused
🙁 грусть frown
😫 устал tired
😩 устал weary
🥱 зевота yawn
😤 злость triumph
😠 злость angry
😡 злость rage angry
🤬 ругань swear curse
😭 плачу cry sob
😢 слеза cry tear
😰 страх anxious sweat
😨 страх fear scared
😱 шок scream fear
😳 смущение flushed
🥺 умоляю pleading
😴 сплю sleep zzz
😷 маска mask sick
🤒 температура sick thermometer
🤕 травма injured bandage
🤢 тошнит nausea sick
🤮 рвота vomit
🤧 чихаю sneeze
🥵 жарко hot
🥶 холодно cold
🥴 пьян woozy drunk
😵 головокружение dizzy
🤯 взрыв mind blown
🤠 ковбой cowboy
🥳 праздник party celebrate
😈 дьявол devil
👿 злой devil angry
💀 череп skull dead
☠️ череп skull
💩 какашка poop
🤡 клоун clown
👻 призрак ghost
👽 инопланетянин alien
👾 монстр alien game
🤖 робот robot
😺 кот cat smile
😹 кот cat joy
😻 кот cat love
🙈 обезьяна see no evil monkey
🙉 обезьяна hear no evil
🙊 обезьяна speak no evil
💋 поцелуй kiss lips
💌 письмо love letter
💘 сердце стрела arrow heart
💝 сердце подарок gift heart
💖 сердце sparkling
💓 сердце beating
💕 сердца два two hearts
💔 разбитое сердце broken heart
❤️ сердце любовь red heart love
🧡 оранжевое сердце orange heart
💛 желтое сердце yellow heart
💚 зеленое сердце green heart
💙 синее сердце blue heart
💜 фиолетовое сердце purple heart
🖤 черное сердце black heart
🤍 белое сердце white heart
🤎 коричневое сердце brown heart
💯 сто 100 score
💢 злость anger
💥 взрыв boom collision
💫 звезда dizzy star
💦 капли sweat drops
💨 ветер dash
💬 сообщение speech chat
💭 мысль thought
💤 сон zzz sleep
🐶 собака dog puppy
🐱 кот cat
🐭 мышь mouse
🐹 хомяк hamster
🐰 заяц rabbit bunny
🦊 лиса fox
🐻 медведь bear
🐼 панда panda
🐨 коала koala
🐯 тигр tiger
🦁 лев lion
🐮 корова cow
🐷 свинья pig
🐸 лягушка frog
🐵 обезьяна monkey
🐔 курица chicken
🐧 пингвин penguin
🐦 птица bird
🐤 цыпленок chick
🦆 утка duck
🦅 орел eagle
🦉 сова owl
🦇 летучая мышь bat
🐺 волк wolf
🐗 кабан boar
🐴 лошадь horse
🦄 единорог unicorn
🐝 пчела bee
🐛 гусеница caterpillar
🦋 бабочка butterfly
🐌 улитка snail
🐞 божья коровка ladybug
🐜 муравей ant
🐢 черепаха turtle
🐍 змея snake
🦎 ящерица lizard
🐙 осьминог octopus
🦑 кальмар squid
🦐 креветка shrimp
🐟 рыба fish
🐬 дельфин dolphin
🐳 кит whale
🦈 акула shark
🐊 крокодил crocodile
🐘 слон elephant
🦒 жираф giraffe
🦘 кенгуру kangaroo
🦩 фламинго flamingo
🦜 попугай parrot
🐇 кролик rabbit
🦔 ёж hedgehog
🐾 лапы paw
🦀 краб crab
🦖 динозавр dinosaur t-rex
🍏 яблоко apple
🍎 яблоко apple red
🍐 груша pear
🍊 апельсин orange мандарин
🍋 лимон lemon
🍌 банан banana
🍉 арбуз watermelon
🍇 виноград grapes
🍓 клубника strawberry
🍒 вишня cherry
🍑 персик peach
🥭 манго mango
🍍 ананас pineapple
🥥 кокос coconut
🥝 киви kiwi
🍅 помидор tomato
🍆 баклажан eggplant
🥑 авокадо avocado
🥦 брокколи broccoli
🥕 морковь carrot
🌽 кукуруза corn
🌶️ перец chili pepper
🥔 картофель potato
🍞 хлеб bread
🥐 круассан croissant
🥖 багет baguette
🧀 сыр cheese
🥚 яйцо egg
🍳 яичница cooking egg
🥞 блины pancakes
🥓 бекон bacon
🍔 бургер burger
🍟 картошка фри fries
🍕 пицца pizza
🌭 хот-дог hotdog
🥪 сэндвич sandwich
🌮 тако taco
🌯 буррито burrito
🥗 салат salad
🍝 паста spaghetti
🍜 лапша noodles
🍲 суп soup
🍣 суши sushi
🍤 креветка tempura
🍙 рисовый шарик rice
🍚 рис rice
🍦 мороженое ice cream
🍩 пончик donut
🍪 печенье cookie
🎂 торт cake birthday
🍰 пирожное cake
🧁 капкейк cupcake
🍫 шоколад chocolate
🍬 конфета candy
🍭 леденец lollipop
🍯 мед honey
☕ кофе coffee
🍵 чай tea
🍺 пиво beer
🍻 пиво cheers
🥂 шампанское champagne
🍷 вино wine
🍸 коктейль cocktail
🍹 коктейль drink
🥤 стакан soda drink
⚽ футбол football soccer
🏀 баскетбол basketball
🏈 американский футбол football
⚾ бейсбол baseball
🎾 теннис tennis
🏐 волейбол volleyball
🏓 пинг-понг table tennis
🏸 бадминтон badminton
🥊 бокс boxing
🎯 мишень target dart
🎮 игра game controller
🎲 кости dice game
🧩 пазл puzzle
🏆 кубок trophy winner
🥇 золото gold medal
🥈 серебро silver medal
🥉 бронза bronze medal
🎫 билет ticket
🎪 цирк circus
🎭 театр theater drama
🎨 палитра art paint
🎬 кино clapper movie film
🎤 микрофон microphone sing караоке
🎧 наушники headphones music
🎼 ноты music score
🎹 пианино piano keyboard
🥁 барабан drum
🎷 саксофон sax
🎺 труба trumpet
🎸 гитара guitar
🎻 скрипка violin
🎵 нота music note
🎶 ноты music notes
🎰 казино slot machine
🎁 подарок gift present
🎈 шарик balloon
🎉 праздник party tada
🎊 конфетти confetti
🎀 бант ribbon
🎄 елка christmas tree новый год
🎃 тыква pumpkin halloween
🎆 фейерверк fireworks
🎇 бенгальский огонь sparkler
🧨 петарда firecracker
✨ искры sparkles magic
🚗 машина car
🚕 такси taxi
🚙 джип suv
🚌 автобус bus
🚓 полиция police
🚑 скорая ambulance
🚒 пожарная fire truck
🚚 грузовик truck
🚲 велосипед bicycle
🛴 самокат scooter
🚨 мигалка siren
🚄 поезд train
✈️ самолет airplane
🚀 ракета rocket космос
🛸 нло ufo
🚁 вертолет helicopter
⛵ парусник sailboat
🚢 корабль ship
🗽 статуя liberty
🗼 башня tower
🏰 замок castle
🏠 дом house home
🏢 офис office
🏫 школа school
⛪ церковь church
⛰️ гора mountain
🌋 вулкан volcano
⛺ палатка tent camping
🌍 земля earth world
🌎 земля earth
🌕 луна moon
🌞 солнце sun
🌈 радуга rainbow
☀️ солнце sun
⭐ звезда star
🌟 звезда star glow
🔥 огонь fire hot
💡 лампочка idea light
📱 телефон phone смартфон
💻 ноутбук laptop
📷 камера camera
📸 фото photo
📺 телевизор tv
📻 радио radio
⏰ будильник alarm clock
⌛ песочные часы hourglass
🔋 батарея battery
🔌 провод plug
💸 деньги money flying
💵 доллар money dollar
💰 мешок денег money bag
💳 карта card credit
💎 алмаз diamond
🔧 ключ wrench tool
🔨 молоток hammer
💣 бомба bomb
🔪 нож knife
🔮 шар crystal ball
💊 таблетка pill
💉 шприц syringe
🧬 днк dna
🧪 колба test tube
🧹 метла broom
🚽 туалет toilet
🚿 душ shower
🔑 ключ key
🚪 дверь door
🛏️ кровать bed
🛒 корзина cart
✉️ письмо email envelope
📩 письмо email
📦 коробка package box
📝 записка memo note
📄 документ page
📊 график chart
📈 рост chart up
📉 падение chart down
📁 папка folder
📅 календарь calendar
🔒 замок lock
🔓 замок unlock
🔐 замок key
📌 кнопка pin
📍 метка location pin
✂️ ножницы scissors
📚 книги books
📖 книга book
🔍 поиск search лупа
🔎 поиск search
🔔 колокольчик bell
🔕 без звука mute
📢 громкоговоритель loudspeaker
✅ галочка check yes
❌ крестик cross no
❓ вопрос question
❗ восклицание exclamation
⚠️ предупреждение warning
🚫 запрет forbidden
👍 палец вверх thumbs up like ок
👎 палец вниз thumbs down
👏 аплодисменты clap
🙏 молитва pray thanks please спасибо
👌 окей ok
✌️ мир victory peace
🤝 рукопожатие handshake
💪 сила muscle flex
👀 глаза eyes
🙌 ура raised hands
👋 привет wave hello пока
🤙 звони call me
🤞 удачи crossed fingers luck
🤟 любовь love you
✋ ладонь hand stop
🖐️ рука hand
👊 кулак fist punch
✊ кулак fist
🤘 рок rock
👆 палец up
👇 палец down
👈 палец left
👉 палец right
🫶 сердце руки heart hands
🙋 рука вопрос raise hand
💅 маникюр nail polish
🤳 селфи selfie
🧠 мозг brain
👶 ребенок baby
🧑 человек person
👨 мужчина man
👩 женщина woman
👴 старик grandpa
👵 бабушка grandma
🧔 борода beard
👑 корона crown king
🎓 выпуск graduation
💼 портфель briefcase работа
🧳 чемодан luggage travel
🌹 роза rose flower
🌸 цветок blossom flower
🌻 подсолнух sunflower
🌲 ель tree
🌳 дерево tree
🍀 клевер clover luck
🌱 росток seedling plant
🍄 гриб mushroom
🌊 волна wave sea
🌧️ дождь rain
❄️ снег snow
⚡ молния lightning
🌙 луна moon night
✔️ галочка check
""".trimIndent()

    private val ENTRIES: List<Pair<String, List<String>>> = RAW.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { line ->
            val parts = line.split(" ").filter { it.isNotEmpty() }
            if (parts.size < 2) null else parts[0] to parts.drop(1).map { it.lowercase() }
        }

    /** Emoji whose keywords start with [query] (any word), in table order. */
    fun search(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return ENTRIES.asSequence()
            .filter { (_, words) -> words.any { it.startsWith(q) } }
            .map { it.first }
            .distinct()
            .take(160)
            .toList()
    }

    /** Skin tone variants (light to dark) for emoji that have a tone, or null. */
    fun toneVariants(e: String): List<String>? {
        if (e.codePointCount(0, e.length) != 1) return null
        val cp = e.codePointAt(0)
        val toned = cp == 0x261D || cp == 0x1F4AA || cp in 0x270A..0x270D ||
            cp in 0x1F446..0x1F450 || cp in 0x1F466..0x1F478 && cp !in 0x1F46A..0x1F46D && cp != 0x1F46F ||
            cp in 0x1F481..0x1F483 || cp in 0x1F485..0x1F487 || cp in 0x1F645..0x1F64F || cp in 0x1F9D1..0x1F9DD
        if (!toned) return null
        return (0 until 5).map { e + cp(0x1F3FB + it) }
    }

    /** Category tab icon and its emoji, in panel order (the "recent" tab is added at runtime). */
    val CATEGORIES: List<Pair<String, List<String>>> = listOf(
        "😀" to SMILEYS.distinct(),
        "👋" to PEOPLE.distinct(),
        "🐶" to ANIMALS.distinct(),
        "🌳" to NATURE.distinct(),
        "🍎" to FOOD.distinct(),
        "⚽" to ACTIVITIES.distinct(),
        "🚗" to TRAVEL.distinct(),
        "💡" to OBJECTS.distinct(),
        "❤️" to SYMBOLS.distinct(),
        "🏁" to FLAGS.distinct()
    )
}
