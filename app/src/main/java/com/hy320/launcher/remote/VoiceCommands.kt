package com.hy320.launcher.remote

import java.text.Normalizer

/**
 * Entende frases faladas em português, com ou sem o nome do assistente na frente (padrão "Jarvis"):
 * "Jarvis, abrir YouTube", "abre no YouTube e toca Resenha dos Amigos",
 * "abrir o YouTube e pesquisar Casimiro", "volume 30", "pausa", "abre o HDMI".
 */
class VoiceCommands(private val commands: RemoteCommands, private val wakeWord: () -> String) {

    private val playVerb = "toc\\w*|coloc\\w*|bot\\w*|assist\\w*|ver|play|reproduz\\w*|escut\\w*|ouvir"
    private val searchVerb = "pesquis\\w*|procur\\w*|busc\\w*|ach\\w*|encontr\\w*"
    private val openVerb = "abr\\w*|entr\\w*|vai|va|ir|lig\\w*|inici\\w*"

    fun run(spoken: String): RemoteCommands.Result {
        val original = spoken.trim()
        var t = normalize(original)

        // Tira o nome do assistente (onde estiver) e palavras de cortesia.
        val wake = wakeVariants().joinToString("|")
        t = t.replace(Regex("^(ei|ok|oi|hey|e ai|fala)\\s+(?=($wake)\\b)"), "")
        t = t.replace(Regex("\\b($wake)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("^(por favor|pfv|pf|voce pode|pode|consegue|quero que voce)\\s+"), "")
            .replace(Regex("\\s+(por favor|pra mim|para mim)$"), "").trim()
        if (t.isEmpty()) return RemoteCommands.Result(true, "Estou ouvindo. Diga um comando, por exemplo: abrir YouTube")

        // Mexer DENTRO do YouTube (menu do vídeo) só dá pelo Bluetooth do app Android.
        if (Regex("assistir (mais )?tarde|ver (mais )?tarde|ver depois|assistir depois").containsMatchIn(t)) {
            return RemoteCommands.Result(false, "Para salvar em Assistir mais tarde, use o app HY320 Controle no Android com o Bluetooth ligado")
        }

        // Volume
        if (Regex("\\b(volume|som)\\b").containsMatchIn(t) || Regex("\\b(mais alto|mais baixo)\\b").containsMatchIn(t)) {
            Regex("\\b(\\d{1,3})\\b").find(t)?.let { return commands.volume("set:${it.groupValues[1]}") }
            if (Regex("\\b(mudo|silencio|tira o som|sem som)\\b").containsMatchIn(t)) return commands.volume("mute")
            val steps = if (Regex("\\b(muito|bastante|bem)\\b").containsMatchIn(t)) 6 else 3
            if (Regex("aument|sobe|subir|mais|alto|maior").containsMatchIn(t)) return repeatVolume("up", steps)
            if (Regex("diminu|abaix|baix|menos|menor|reduz").containsMatchIn(t)) return repeatVolume("down", steps)
        }
        if (Regex("^(mudo|silencio|tira o som|modo silencioso)$").containsMatchIn(t)) return commands.volume("mute")

        // Mídia
        if (Regex("^(pausa|pause|pausar|para|parar|pare)( o video| a musica| tudo)?$").containsMatchIn(t)) return commands.media("pause")
        if (Regex("^(continua|continuar|continue|play|despausa|despausar|retoma|retomar|solta|tocar|toca)( o video| a musica)?$").containsMatchIn(t)) return commands.media("play")
        if (Regex("^(proximo|proxima|pula|pular|passa|avancar)( video| musica| episodio)?$").containsMatchIn(t)) return commands.media("next")
        if (Regex("^(anterior|volta o video|video anterior|musica anterior)$").containsMatchIn(t)) return commands.media("previous")

        // Lugares fixos
        if (Regex("^(volta(r)?( para| pro| ao)? (o )?)?(inicio|tela inicial|home|menu principal|comeco)$").containsMatchIn(t)) return commands.home()
        if (Regex("^(($openVerb|coloc\\w*|bot\\w*|mud\\w* para|troc\\w* para)( para| pro| pra| no| na| em)?\\s+)?(o |a )?(hdmi|entrada hdmi|videogame|computador|notebook)$").containsMatchIn(t)) return commands.hdmi()

        // Composto: "abrir (no) YouTube (e) tocar X" / "YouTube pesquisa X" / "abre a Netflix e procura X"
        Regex("^(?:(?:$openVerb)\\s+)?(?:o |a |no |na |em )?(youtube|netflix)\\s*(?:e |, |pra |para |e ai )?\\s*(.*)$").find(t)?.let { m ->
            val service = m.groupValues[1]
            val rest = m.groupValues[2].trim()
            if (rest.isNotEmpty()) return runOn(service, rest, original)
        }

        // "tocar X no YouTube", "pesquisar X", "coloca X", "quero ver X na Netflix"
        Regex("^(?:quero |vamos )?($playVerb|$searchVerb)\\s+(?:o |a |os |as |um |uma |por |pelo |pela )?(.+)$").find(t)?.let { m ->
            val verb = m.groupValues[1]
            var query = m.groupValues[2]
            val service = when {
                Regex("\\b(na|no|da|do|pela|pelo) netflix$").containsMatchIn(query) -> "netflix"
                else -> "youtube"
            }
            query = query.replace(Regex("\\s*\\b(no|na|do|da|pelo|pela) (youtube|netflix)$"), "").trim()
            if (Regex("^(youtube|netflix|hdmi)$").matches(query)) return openByName(query)!!
            return runOn(service, "$verb $query", original)
        }

        // Abrir: "abrir YouTube", "abre a Netflix", "abre configurações", "abre o Spotify"
        val open = Regex("^(?:$openVerb|mostr\\w*)(?:\\s+(?:para|pro|pra|no|na|em))?(?:\\s+(?:o|a|os|as))?\\s+(.+)$").find(t)
        val target = open?.groupValues?.last()?.trim() ?: t
        return openByName(target) ?: RemoteCommands.Result(
            false,
            if (open != null) "Não achei o app \"${open.groupValues.last()}\""
            else "Não entendi \"$original\". Tente: abrir YouTube, tocar ..., pesquisar ..., volume 30, pausa",
        )
    }

    /** Ação dentro do YouTube/Netflix: tocar (abre o vídeo direto) ou pesquisar (abre os resultados). */
    private fun runOn(service: String, rest: String, original: String): RemoteCommands.Result {
        val play = Regex("^($playVerb)\\s+(?:o |a |os |as |um |uma )?(.+)$").find(rest)
        val search = Regex("^($searchVerb)\\s+(?:por |pelo |pela |o |a |os |as |um |uma )?(.+)$").find(rest)
        val raw = (play ?: search)?.groupValues?.get(2) ?: rest
        val cleaned = raw.replace(Regex("^(o )?(video|videos|musica|musicas|clipe|filme|serie|canal)( de| do| da| dos| das)?\\s+"), "").trim()
        val query = recoverCase(original, cleaned.ifEmpty { raw })
        return when {
            service == "netflix" -> commands.searchNetflix(query)
            play != null -> commands.playYoutube(query)
            else -> commands.searchYoutube(query)
        }
    }

    private fun wakeVariants(): List<String> {
        val name = normalize(wakeWord()).ifEmpty { "jarvis" }
        val list = mutableListOf(Regex.escape(name))
        if (name == "jarvis") list += listOf("jarves", "jarbas", "javis", "djarvis", "jervis")
        return list
    }

    private fun repeatVolume(direction: String, steps: Int): RemoteCommands.Result {
        var r = commands.volume(direction)
        repeat(steps - 1) { r = commands.volume(direction) }
        return r
    }

    private fun openByName(name: String): RemoteCommands.Result? {
        val n = name.replace(Regex("\\b(app|aplicativo)( do| da)?\\b"), "").trim()
        when {
            n.isEmpty() -> return null
            Regex("^(you ?tube|iutubi|youtub)").containsMatchIn(n) -> return commands.youtube()
            Regex("^(netflix|netiflix|netflics)").containsMatchIn(n) -> return commands.netflix()
            Regex("^(hdmi|entrada)").containsMatchIn(n) -> return commands.hdmi()
            Regex("^(configurac|ajustes|definic)").containsMatchIn(n) -> return commands.settings()
            Regex("^(calendario|agenda|feriado)").containsMatchIn(n) -> return commands.calendar()
            Regex("^(inicio|tela inicial|home)").containsMatchIn(n) -> return commands.home()
        }
        val apps = commands.apps()
        val found = apps.firstOrNull { normalize(it.label) == n }
            ?: apps.firstOrNull { normalize(it.label).startsWith(n) }
            ?: apps.firstOrNull { normalize(it.label).contains(n) }
            ?: apps.firstOrNull { app ->
                val words = normalize(app.label).split(' ').filter { it.length > 2 }
                words.isNotEmpty() && words.any { w -> n.split(' ').any { it == w } }
            }
        return found?.let { commands.open(it) }
    }

    /** Usa o texto original (com maiúsculas e acentos) na pesquisa, quando der. */
    private fun recoverCase(original: String, normalizedPart: String): String {
        val words = original.split(Regex("\\s+"))
        val target = normalizedPart.split(' ')
        for (start in words.indices) {
            val slice = words.drop(start).take(target.size)
            if (slice.size == target.size && slice.map { normalize(it) } == target) {
                return slice.joinToString(" ").trim(',', '.', '!', '?')
            }
        }
        return normalizedPart
    }

    companion object {
        fun normalize(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .replace(Regex("[^a-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
