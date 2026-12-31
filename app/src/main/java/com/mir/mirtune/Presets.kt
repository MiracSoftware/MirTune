package com.mir.mirtune

/** Kullanıcının adlandırdığı ön ayar: o anki tüm ses ayarlarının kopyası. */
data class SavedPreset(val name: String, val settings: Settings)

const val MAX_NAME = 16

fun cleanName(name: String) = name.replace("|", " ").replace("\n", " ").trim().take(MAX_NAME)

/** Ön ayarın taşıdığı alanları uygular; "Özel" ve müzik hafızası olduğu gibi kalır. */
fun Settings.load(p: SavedPreset) = p.settings.copy(
    customGains = customGains, customBass = customBass, musicGains = musicGains, musicBass = musicBass,
)

fun Settings.matches(p: SavedPreset) = load(p) == this

/** Aynı adda ön ayar varsa yerine yazar, yoksa sona ekler. */
fun List<SavedPreset>.save(name: String, s: Settings): List<SavedPreset> {
    val clean = cleanName(name)
    if (clean.isEmpty()) return this
    val new = SavedPreset(clean, s.copy(customGains = null, customBass = 0f, musicGains = null, musicBass = 0f))
    return if (any { it.name == clean }) map { if (it.name == clean) new else it } else this + new
}

/** Yeni ad boşsa veya başka bir ön ayarda kullanılıyorsa değişmez. */
fun List<SavedPreset>.rename(old: String, new: String): List<SavedPreset> {
    val clean = cleanName(new)
    if (clean.isEmpty() || any { it.name == clean }) return this
    return map { if (it.name == old) it.copy(name = clean) else it }
}

fun List<SavedPreset>.delete(name: String) = filterNot { it.name == name }

fun encodePresets(list: List<SavedPreset>) = list.joinToString("\n") { (name, s) ->
    listOf(
        name, encodeGains(s.gains), s.bass, s.floorHz, s.outdoorFloorHz, s.limiterDb,
        s.smart, s.outdoor, s.usage.name, s.surround, s.spatial,
    ).joinToString("|")
}

/** Bozuk satırlar atlanır. */
fun decodePresets(text: String?): List<SavedPreset> = text.orEmpty().split("\n").mapNotNull { line ->
    val f = line.split("|")
    if (f.size != 11) return@mapNotNull null
    val usage = Usage.entries.firstOrNull { it.name == f[8] } ?: return@mapNotNull null
    SavedPreset(
        f[0],
        Settings(
            gains = decodeGains(f[1]),
            bass = f[2].toFloatOrNull() ?: return@mapNotNull null,
            floorHz = f[3].toFloatOrNull() ?: return@mapNotNull null,
            outdoorFloorHz = f[4].toFloatOrNull() ?: return@mapNotNull null,
            limiterDb = f[5].toFloatOrNull() ?: return@mapNotNull null,
            smart = f[6].toBoolean(),
            outdoor = f[7].toBoolean(),
            usage = usage,
            surround = f[9].toBoolean(),
            spatial = f[10].toFloatOrNull() ?: return@mapNotNull null,
        ),
    )
}
