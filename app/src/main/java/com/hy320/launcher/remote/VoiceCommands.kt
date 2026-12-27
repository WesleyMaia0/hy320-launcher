package com.hy320.launcher.remote

import java.text.Normalizer

/**
 * Entende frases faladas em português, com ou sem "Jarvis" na frente:
 * "Jarvis, abrir YouTube", "coloca música do Legião Urbana", "volume 30", "pausa", "abre o HDMI".
 */
class VoiceCommands(private val commands: RemoteCommands) {

    fun run(spoken: String): RemoteCommands.Result {
        val original = spoken.trim()
        var t = normalize(original)
        t = t.replace(Regex("^(ei |ok |oi |hey )?(jarvis|jarves|jarbas|javis|djarvis)\\b"), "").trim()
        t = t.replace(Regex("^(por favor|pfv|pf)\\b"), "").replace(Regex("\\b(por favor)$"), "").trim()
        if (t.isEmpty()) return RemoteCommands.Result(true, "Estou ouvindo. Diga um comando, por exemplo: abrir YouTube")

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
        if (Regex("^(continua|continuar|continue|play|despausa|despausar|retoma|retomar|solta|tocar)( o video| a musica)?$").containsMatchIn(t)) return commands.media("play")
        if (Regex("^(proximo|proxima|pula|pular|passa|avancar)( video| musica| episodio)?$").containsMatchIn(t)) return commands.media("next")
        if (Regex("^(anterior|volta o video|video anterior|musica anterior)$").containsMatchIn(t)) return commands.media("previous")

        // Lugares fixos
        if (Regex("^(volta(r)?( para| pro| ao)? (o )?)?(inicio|tela inicial|home|menu principal|comeco)$").containsMatchIn(t)) return commands.home()
        if (Regex("^(abr[aei]r?|abre|entra(r)?( no| na)?|vai( para| pro| pra)?|ir( para| pro| pra)?|liga(r)?|coloca(r)?|bota(r)?|muda(r)? para|troca(r)? para)? ?(o |a |no |na )?(hdmi|entrada hdmi|videogame|computador|notebook)$").containsMatchIn(t)) return commands.hdmi()

        // Pesquisas: "pesquisar X", "toca X no youtube", "coloca X", "quero ver X na netflix"
        val search = Regex("^(pesquis[ae]r?|procur[ae]r?|busc[ae]r?|toc[ae]r?|toca|coloc[ae]r?|bot[ae]r?|assistir|quero ver|quero assistir|ver|play)( o| a| os| as| um| uma)? (.+)$").find(t)
        if (search != null) {
            var query = search.groupValues[3]
            val onNetflix = Regex("\\b(na|no) netflix$").containsMatchIn(query)
            query = query.replace(Regex("\\b(no|na|do|pelo) (youtube|netflix)$"), "").trim()
            query = query.replace(Regex("^(video|videos|musica|musicas) (de|do|da|dos|das)? ?"), "").trim()
            if (Regex("^(youtube|netflix|hdmi)$").matches(query)) return openByName(query)!!
            val pretty = recoverCase(original, query)
            if (query.isEmpty()) return if (onNetflix) commands.netflix() else commands.youtube()
            return if (onNetflix) commands.searchNetflix(pretty) else commands.searchYoutube(pretty)
        }

        // Abrir: "abrir YouTube", "abre a Netflix", "abre configurações", "abre o Spotify"
        val open = Regex("^(abr[aei]r?|abre|inici[ae]r?|entra(r)?( no| na| em)?|vai( para| pro| pra| no| na)|ir( para| pro| pra)|liga(r)?|mostra(r)?)( o| a| os| as)? (.+)$").find(t)
        val target = open?.groupValues?.last()?.trim() ?: t
        return openByName(target) ?: RemoteCommands.Result(
            false,
            if (open != null) "Não achei o app \"${open.groupValues.last()}\"" else "Não entendi \"$original\". Tente: abrir YouTube, pesquisar..., volume 30, pausa",
        )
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
        val exact = apps.firstOrNull { normalize(it.label) == n }
            ?: apps.firstOrNull { normalize(it.label).startsWith(n) }
            ?: apps.firstOrNull { normalize(it.label).contains(n) }
            ?: apps.firstOrNull { app ->
                val words = normalize(app.label).split(' ').filter { it.length > 2 }
                words.isNotEmpty() && words.any { w -> n.split(' ').any { it == w } }
            }
        return exact?.let { commands.open(it) }
    }

    /** Usa o texto original (com maiúsculas e acentos) na pesquisa, quando der. */
    private fun recoverCase(original: String, normalizedPart: String): String {
        val words = original.split(Regex("\\s+"))
        val target = normalizedPart.split(' ')
        for (start in words.indices) {
            val slice = words.drop(start).take(target.size)
            if (slice.size == target.size && slice.map { normalize(it) } == target) return slice.joinToString(" ")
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
