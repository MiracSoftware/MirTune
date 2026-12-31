package com.mir.mirtune

/** Kullanıcının adlandırdığı ön ayar: o anki tüm ses ayarlarının kopyası. */
data class SavedPreset(val name: String, val settings: Settings)

const val MAX_NAME = 16

fun cleanName(name: String) = name.replace("|", " ").replace("\n", " ").trim().take(MAX_NAME)

/** Ön ayarın taşıdığı alanları uygular; müzik modu hafızası ve güç zorlama süresi olduğu gibi kalır. */
fun Settings.load(p: SavedPreset) = p.settings.copy(musicMode = musicMode, boostUntil = boostUntil)

fun Settings.matches(p: SavedPreset) = load(p) == this

/** Aynı adda ön ayar varsa yerine yazar, yoksa sona ekler. */
fun List<SavedPreset>.save(name: String, s: Settings): List<SavedPreset> {
    val clean = cleanName(name)
    if (clean.isEmpty()) return this
    val new = SavedPreset(clean, s.copy(musicMode = null, boostUntil = 0))
    return if (any { it.name == clean }) map { if (it.name == clean) new else it } else this + new
}

/** Yeni ad boşsa veya başka bir ön ayarda kullanılıyorsa değişmez. */
fun List<SavedPreset>.rename(old: String, new: String): List<SavedPreset> {
    val clean = cleanName(new)
    if (clean.isEmpty() || any { it.name == clean }) return this
    return map { if (it.name == old) it.copy(name = clean) else it }
}

fun List<SavedPreset>.delete(name: String) = filterNot { it.name == name }

private const val FIELDS = 17

fun encodePresets(list: List<SavedPreset>) = list.joinToString("\n") { (name, s) ->
    listOf(
        name, encodeGains(s.gains), s.bass, s.floorHz, s.outdoorFloorHz, s.limiterDb,
        s.outdoor, s.usage.name, s.surround, s.spatial, s.mode.orEmpty(),
        s.sources, s.vibe, s.kickStyle, s.kickMs, s.subLo, s.subHi,
    ).joinToString("|")
}

/** Eski satırlar (11: 1.2, 15: 2.1, 20: 2.2) yeni düzene çevrilir. */
private fun upgrade(f: List<String>): List<String>? {
    if (f.size == FIELDS) return f
    if (f.size != 11 && f.size != 15 && f.size != 20) return null
    val kick = f.getOrNull(12)?.toFloatOrNull() ?: 0f
    val sub = f.getOrNull(13)?.toFloatOrNull() ?: 0f
    val sources = (if (kick > 0f) Source.KICK.bit else 0) or (if (sub > 0f) Source.SUB.bit else 0)
    // 6. alan kaldırılan "akıllı bas".
    return f.subList(0, 6) + f.subList(7, 11) + listOf(
        f.getOrElse(11) { "" }, "$sources", f.getOrElse(14) { "0.7" },
        f.getOrElse(15) { "0" }, f.getOrElse(16) { "35.0" }, "36.0", "56.0",
    )
}

/** Bozuk satırlar atlanır. */
fun decodePresets(text: String?): List<SavedPreset> = text.orEmpty().split("\n").mapNotNull { line ->
    val f = upgrade(line.split("|")) ?: return@mapNotNull null
    val usage = Usage.entries.firstOrNull { it.name == f[7] } ?: return@mapNotNull null
    SavedPreset(
        f[0],
        Settings(
            gains = decodeGains(f[1]),
            bass = f[2].toFloatOrNull() ?: return@mapNotNull null,
            floorHz = f[3].toFloatOrNull() ?: return@mapNotNull null,
            outdoorFloorHz = f[4].toFloatOrNull() ?: return@mapNotNull null,
            limiterDb = f[5].toFloatOrNull() ?: return@mapNotNull null,
            outdoor = f[6].toBoolean(),
            usage = usage,
            surround = f[8].toBoolean(),
            spatial = f[9].toFloatOrNull() ?: return@mapNotNull null,
            mode = f[10].ifEmpty { null },
            sources = f[11].toIntOrNull() ?: 0,
            vibe = f[12].toFloatOrNull() ?: 0.7f,
            kickStyle = f[13].toIntOrNull() ?: 0,
            kickMs = f[14].toFloatOrNull() ?: 35f,
            subLo = f[15].toFloatOrNull() ?: 36f,
            subHi = f[16].toFloatOrNull() ?: 56f,
        ),
    )
}
