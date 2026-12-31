package com.mir.mirtune

/** Kullanıcının adlandırdığı ön ayar: o anki tüm ses ayarlarının kopyası. */
data class SavedPreset(val name: String, val settings: Settings)

const val MAX_NAME = 16

fun cleanName(name: String) = name.replace("|", " ").replace("\n", " ").trim().take(MAX_NAME)

/** Ön ayarın taşıdığı alanları uygular; müzik modu hafızası olduğu gibi kalır. */
fun Settings.load(p: SavedPreset) = p.settings.copy(musicMode = musicMode)

fun Settings.matches(p: SavedPreset) = load(p) == this

/** Aynı adda ön ayar varsa yerine yazar, yoksa sona ekler. */
fun List<SavedPreset>.save(name: String, s: Settings): List<SavedPreset> {
    val clean = cleanName(name)
    if (clean.isEmpty()) return this
    val new = SavedPreset(clean, s.copy(musicMode = null))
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
        s.smart, s.outdoor, s.usage.name, s.surround, s.spatial, s.mode.orEmpty(), s.kick, s.sub, s.vibe,
        s.kickStyle, s.kickMs, s.subStyle, s.tailMs, s.sens,
    ).joinToString("|")
}

/** Bozuk satırlar atlanır. */
fun decodePresets(text: String?): List<SavedPreset> = text.orEmpty().split("\n").mapNotNull { line ->
    val f = line.split("|")
    if (f.size != 11 && f.size != 15 && f.size != 20) return@mapNotNull null // 11: 1.2, 15: 2.1 kaydı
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
            mode = f.getOrNull(11)?.ifEmpty { null },
            kick = f.getOrNull(12)?.toFloatOrNull() ?: 0f,
            sub = f.getOrNull(13)?.toFloatOrNull() ?: 0f,
            vibe = f.getOrNull(14)?.toFloatOrNull() ?: 0.7f,
            kickStyle = f.getOrNull(15)?.toIntOrNull() ?: 0,
            kickMs = f.getOrNull(16)?.toFloatOrNull() ?: 35f,
            subStyle = f.getOrNull(17)?.toIntOrNull() ?: 0,
            tailMs = f.getOrNull(18)?.toFloatOrNull() ?: 300f,
            sens = f.getOrNull(19)?.toFloatOrNull() ?: 0.5f,
        ),
    )
}
