# HY320 Home: tela inicial do projetor HY320

Uma tela inicial leve para o projetor **HY320MINI** (Android 13, 2 GB de RAM), nas cores azul, roxo, preto e branco.

📘 **Documentação completa** (o que já foi feito, dificuldades, como atualizar): [DOCUMENTACAO.md](DOCUMENTACAO.md)

- **Destaques:** HDMI, YouTube e Netflix
- **Todos os apps** em grade, com animações suaves de foco
- **Atualização automática** pelo GitHub
- Botão de **Configurações** que abre o menu Android completo (escondido pelo fabricante)

## Como as atualizações chegam ao projetor

```
alteração aprovada na branch main
        ↓
GitHub Actions compila e assina o APK → publica um Release "vN"
        ↓
o projetor verifica o GitHub (20 s depois de ligar e a cada 6 h,
ou pelo botão ⟳) → baixa → instala
```

Se o Android pedir, aparece **"Instalar?"** na tela: confirme com o controle.

Só quem é colaborador deste repositório consegue publicar versões. Todo APK é assinado com a chave do projeto, e o Android recusa qualquer atualização assinada com outra chave.

## Primeira instalação (só uma vez, pelo pendrive)

1. Na aba **Releases** deste repositório, baixe o `HY320-Launcher-vN.apk` mais recente.
2. Copie para um pendrive, ligue no projetor e abra o arquivo pelo gerenciador de arquivos.
3. Se pedir, permita "instalar apps desconhecidos" para o gerenciador de arquivos.
4. Aperte o botão **Home** do controle e escolha **HY320 Home** → **Sempre**.

## Como contribuir

1. Crie uma branch, faça a alteração e abra um **Pull Request**. O GitHub compila para conferir se está tudo certo.
2. Depois de aprovado e mesclado na `main`, a nova versão é publicada e chega sozinha ao projetor.

## Estrutura

| Caminho | O que é |
|---|---|
| `app/src/main/java/com/hy320/launcher/MainActivity.kt` | A tela inicial |
| `.../HdmiLauncher.kt` | Como o botão HDMI encontra a entrada |
| `.../Updater.kt` | Atualização pelo GitHub |
| `app/src/main/res/` | Layout, cores e ícones |
| `.github/workflows/build-release.yml` | Compilação e publicação automáticas |

## Chave de assinatura

A chave **não fica no repositório**. Ela está nos *Secrets* do GitHub (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), e o dono guarda uma cópia de segurança fora do GitHub. **Se a chave for perdida, o projetor não aceita mais atualizações**: seria preciso desinstalar e instalar de novo pelo pendrive.
