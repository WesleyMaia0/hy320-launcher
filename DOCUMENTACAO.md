# HY320 Home: documentação do projeto

Tudo o que foi feito até agora na tela inicial do projetor HY320: o que existe, como usar, como atualizar e o que deu errado no caminho.

*Atualizado em 27/12/2026 · versão publicada: v16*

---

## 1. Resumo

O **HY320 Home** substitui a tela inicial de fábrica do projetor (o app **CPTP_LAUNCHER**). É um app Android comum:

- é instalado uma única vez pelo pendrive;
- depois disso se atualiza sozinho pelo GitHub.

Cada mudança enviada para este repositório vira uma nova versão. O GitHub compila e publica essa versão, e o projetor a baixa sozinho.

- **Repositório:** https://github.com/WesleyMaia0/hy320-launcher (público)
- **Cores:** azul, roxo, preto e branco, com animações suaves
- **Destaques principais:** HDMI, YouTube e Netflix

---

## 2. O aparelho

| Item | Valor |
|---|---|
| Modelo | HY320MINI |
| Sistema | Android 13 (chip Allwinner) |
| Memória | 2 GB de RAM, 16 GB de armazenamento |
| Firmware | `Projector_Android13_12_202608062136-release-keys` (travado pelo fabricante) |
| Tela inicial de fábrica | `CPTP_LAUNCHER` (app de sistema) |
| Configurações completas do Android | `com.android.tv.settings` (o fabricante esconde do menu) |

**O que o fabricante bloqueou ou removeu:**

- **ADB:**
  - O item "Internet Adb" existe nas opções do desenvolvedor, mas não abre porta nenhuma (testado várias vezes, inclusive depois de reiniciar).
  - O cabo USB macho-macho testado não foi reconhecido pelo computador. Provavelmente era só de energia.
- **Acessibilidade:** a tela não existe neste projetor.
- **"Sobrepor a outros apps":** a tela não existe neste projetor.
- **Play Store:** não instala nada.
- **Apps de sistema** (como o CPTP_LAUNCHER e o ClearMemory) não podem ser desinstalados nem desativados pelo menu.

⚠️ **Não mexer:**
- **"Go to Loader"**: entra no modo de gravação de firmware.
- O menu de testes de fábrica, que abre ao clicar várias vezes na versão do Kernel.

---

## 3. O que já foi desenvolvido

### Tela inicial
- **Barra superior:** relógio e data, botão de pesquisa, Calendário, Otimizar, Atualizar (⟳) e Configurações (engrenagem).
- **Destaques:** cartões grandes no topo.
  - YouTube e Netflix aparecem **só com a logo**, e o cartão fica na cor da marca: branco no YouTube, preto na Netflix.
  - O HDMI mantém o nome escrito.
- **Grade de apps:** os demais apps em 6 colunas, com animação de foco.
- **Apps ocultos:** um cartão no fim da grade dá acesso aos apps escondidos.
- Os dois apps "Configurações" do fabricante foram ocultados automaticamente, porque levavam de volta para a tela antiga. As configurações da HY320 Home substituem os dois.
- **Avisos** aparecem numa "pílula" por cima da tela, sem empurrar a barra de pesquisa.

### Segurar OK (ou a tecla Menu) sobre um app
Abre um menu roxo com estas opções:
- Abrir
- Fixar ou tirar dos destaques
- Mover para a esquerda ou para a direita nos destaques
- Ocultar
- Desinstalar
- Informações do app

### Pesquisa
- Tela própria, com teclado roxo no estilo do YouTube: letras, números, Espaço, Apagar, Limpar e Pesquisar.
- Mostra os apps encontrados.
- Tem atalhos para pesquisar no YouTube, na internet ou na loja.

### HDMI
O cartão HDMI abre o app de entrada HDMI do fabricante. Já foi confirmado que funciona, e ele não aparece repetido na grade.

### Configurações (engrenagem)
Tudo abre dentro da HY320 Home, e o Voltar retorna para ela, não para a tela antiga. Os itens são:
- Guardião
- Protetor de tela
- Wi-Fi (mostra o IP)
- Bluetooth
- Imagem (app de keystone do fabricante)
- Som
- Data e hora
- Apps
- Armazenamento
- Desenvolvedor
- Sobre
- Todas as configurações

Quando o Android tem dois apps para a mesma tela, a HY320 Home escolhe sozinha o do Android TV. Assim não aparece mais a pergunta "Complete a ação usando".

### Otimizar
- Libera memória, fechando processos em segundo plano.
- Lista os apps que pesam ou atrapalham (tela inicial antiga, ClearMemory, limpadores) com o botão **Desinstalar**. Para apps de sistema, o Android só permite desativar, e neste projetor nem isso funcionou.
- Tem atalhos para as velocidades de animação.

### Calendário
- Mostra o mês, com hoje em azul, feriados em rosa e datas comemorativas em roxo.
- Lista os feriados do mês e mostra quantos dias faltam para o próximo.
- Inclui os feriados nacionais, com Carnaval, Sexta-feira Santa e Corpus Christi calculados para cada ano, e datas como Dia das Mães, dos Pais e dos Namorados.
- Para trocar de mês, use as setas ‹ › ou as teclas de canal do controle.
- Feriados estaduais e municipais ainda não estão incluídos.

### Protetor de tela "HY320 Home: fotos"
- Passa as fotos devagar, com efeito de esmaecer, relógio e data.
- **As fotos vêm de dois lugares:**
  1. **Pendrive:** uma pasta chamada `HY320` com as fotos dentro. É preciso permitir o acesso uma vez, em Configurações › Protetor de tela.
  2. **GitHub:** a pasta [`protetor/`](protetor/) deste repositório. O projetor baixa sozinho, ou na hora em "Baixar fotos do GitHub agora".
- Ao apertar uma tecla, o protetor abre a HY320 Home antes de fechar, para não cair na tela antiga.
- Para ativar: Configurações › Protetor de tela › "Usar as fotos da HY320 como protetor".

### Controle pelo celular (app HY320 Controle)
O controle físico do projetor é lento e falha. Por isso existe um app para **celular Android** que transforma o celular num controle Bluetooth.
- **Como funciona:** o projetor enxerga o celular como um teclado, controle e mouse Bluetooth de verdade. A tecla é enviada no instante do toque e funciona em qualquer app, inclusive YouTube e Netflix.
- **Botões:**
  - setas e OK, que repetem enquanto você segura;
  - Voltar, Início e Menu;
  - volume, mudo e play/pausa;
  - liga/desliga.
  - Os botões de volume do próprio celular também controlam o volume do projetor.
- **Teclado:** o que é digitado no celular aparece na hora no projetor. Acentos saem sem acento, porque o projetor usa teclado americano.
- **Mouse:** uma área de toque move o cursor; tocar clica e dois dedos rolam.
- **Link fixo para baixar no celular:** `github.com/WesleyMaia0/hy320-launcher/releases/latest/download/HY320-Controle.apk`
- **Parear (uma vez só):**
  1. No projetor, abra Configurações › **Controle pelo celular** › Deixar o projetor visível.
  2. No celular, abra o app e toque em **Conectar**.
  3. Escolha o projetor e confirme o código nos dois aparelhos.
- **Limites:**
  - Precisa de Android 9 ou mais novo, e alguns fabricantes desligam esse recurso.
  - **iPhone não pode** ser controle Bluetooth, porque a Apple bloqueia.
  - O app Google TV também foi testado e não encontrou o projetor.

### Controle pelo site e voz (iPhone, computador e Android)
A HY320 Home tem um **site de controle** servido pelo próprio projetor, no Wi-Fi de casa. O endereço aparece em Configurações › **Controle pelo site e voz** (ex.: `http://IP-DO-PROJETOR:8320`).

**O que o site faz:**
- **Abrir:** apps, HDMI, YouTube e Netflix, mesmo com outro app aberto.
- **Pesquisar no YouTube:** o vídeo abre direto no projetor.
- **Mídia:** play/pausa, próximo e anterior.
- **Volume:** botões e barra.
- **Setas e OK:** só nas telas da HY320 Home.
- **Voz:** "Jarvis, abrir YouTube", "tocar Legião Urbana", "volume 30", "pausa", "abrir HDMI", "voltar para o início".

**Quem pode controlar:**
- Um aparelho novo só entra digitando o **código de 4 números que aparece na tela do projetor**.
- O primeiro aparelho liberado vira o **dono** e pode remover os outros pelo site.
- O projetor também remove aparelhos em Configurações › Controle pelo site e voz.
- O GitHub continua controlando quem pode mudar o sistema.

**Limites:**
- **Setas dentro de outros apps:** o Android não deixa um app comum apertar teclas dentro de outros apps sem Acessibilidade ou ADB. Por isso, dentro do YouTube e da Netflix, as setas pelo site não funcionam. Use o app HY320 Controle (Bluetooth) ou o controle.
- **Abrir apps pela rede:** só funciona quando a HY320 Home é a **tela inicial padrão**, porque o Android só dá essa permissão para a tela inicial.
- **Microfone do site:**
  - Navegadores só liberam o microfone em sites `https`, e o site do projetor é `http`.
  - No site, o 🎤 usa o **microfone do teclado** do celular. No computador, use Win + H no Windows ou Fn Fn no Mac.
  - No app Android, o microfone funciona direto.

**No app HY320 Controle (Android):**
- O botão **Falar** e o **Modo Jarvis** usam o Wi-Fi.
- O Modo Jarvis fica ouvindo enquanto o app está aberto e só age quando a frase tem "Jarvis".
- O app acha o projetor sozinho na rede e pede o código na primeira vez.
- Bluetooth (setas) e Wi-Fi (voz e apps) funcionam juntos.

**Código:** `app/src/main/java/com/hy320/launcher/remote/`:
- `HttpServer.kt`: servidor;
- `RemoteService.kt`: rotas;
- `RemoteAccess.kt`: códigos e aparelhos;
- `RemoteCommands.kt`: ações;
- `VoiceCommands.kt`: frases;
- `PairActivity.kt`: código na tela.

O site fica em `app/src/main/assets/web/index.html`.

### Site na internet (Cloudflare), desde a v19
- **Endereço fixo:** https://hy320.painel-pessoal.workers.dev
- **Como entrar:**
  1. Abra o endereço e digite o **código do controle** (8 letras e números).
  2. O código aparece na tela inicial do projetor, ao lado da versão.
  3. Toque em **Mostrar código no projetor** e digite os 4 números que aparecem na tela.
- **Link direto:** `https://hy320.painel-pessoal.workers.dev/CODIGO`.
- **Vantagens:** como é `https`, o **microfone funciona direto** no iPhone e no computador. Funciona de qualquer lugar com internet, não só no Wi-Fi de casa.
- **Como funciona:**
  - O projetor abre uma conexão com o Cloudflare (`RelayClient.kt`).
  - O site manda cada pedido por essa conexão (Worker + Durable Object `Room`, em `cloudflare/src/index.js`).
- **Segurança:**
  - A regra do código de 4 números continua valendo.
  - O primeiro projetor que usa um código fica dono dele. Outro aparelho com o mesmo código é recusado.
- **Publicar mudanças no Cloudflare:** a pasta `cloudflare/` **não** é publicada pelo GitHub Actions. No PC (já logado na conta Cloudflare pessoal), rode `npx wrangler deploy` dentro de `cloudflare/`.
- **Endereço local:** continua funcionando em `http://IP-DO-PROJETOR:8320`. Atenção ao formato: `http://` com dois pontos e barras, e `:8320` com dois pontos.

### Nome do assistente e indicador na tela (v17)
- **Trocar o nome do assistente:** pela engrenagem do app ou do site, o "Jarvis" pode virar qualquer nome.
- **Frases compostas:** "abrir no YouTube e tocar resenha dos amigos" toca o primeiro vídeo da busca. "abrir no YouTube e pesquisar fulano" abre a busca.
- **Bolinha animada no app e no site:**
  - **Ouvindo:** mostra o que está sendo falado.
  - **Fazendo:** o projetor está executando o pedido.
  - **Concluído:** terminou.

### Site e app repaginados (v21)
- **Site:** visual e animações da Barra do Wesley (`C:\barra-wesley\src\animacoes.ts` e `estilo.css`):
  - vidro escuro, luz que corre no topo, fundo que respira;
  - abas que deslizam, botões com mola e onda no toque, ímã no mouse;
  - balão no volume, esqueleto piscando enquanto as logos carregam.
- **Barra de pesquisa:** sugere "Pesquisar no YouTube", "Tocar no YouTube", os apps com o nome digitado e "Pedir ao Jarvis". O microfone vermelho da barra é o **microfone do YouTube**: o que você fala vira pesquisa no YouTube do projetor.
- **Microfone:** toque, fale, e o comando vai sozinho quando você para de falar (sem apertar OK). No endereço local (`http://IP:8320`) o navegador não libera o microfone, então o site manda sozinho para o site seguro do Cloudflare.
- **Robô:** no lugar de "Modo Jarvis". Aceso e pulsando = ouvindo; apagado = desligado.
- **Novidades:** quando o projetor atualiza, o site mostra uma vez o que mudou. Também dá para abrir pelo botão ✨. O texto vem da mensagem do commit, que o GitHub grava dentro dos apps (`notes.txt`, passo "Gravar novidades dentro dos apps" do workflow).
- **Logos dos apps:** pelo Cloudflare o projetor recebia uma senha vazia nas imagens e recusava. Corrigido em `RemoteService.kt`.
- **App do celular:**
  - sem o botão "Trocar": o projetor é sempre o mesmo, e parear de novo fica na engrenagem;
  - robô liga/desliga, microfone grande, microfone do YouTube;
  - botão **Assistir mais tarde**: segura OK por 1,5 s sobre o vídeo em destaque, desce uma opção e aperta OK;
  - mouse com **sensibilidade** de 1 a 10, pinçar para zoom (Ctrl + rodinha), toque com dois dedos para voltar;
  - animações de toque;
  - aviso "App atualizado para a vN" com o que mudou.
- **Voz pelo app Android (Bluetooth):** "Jarvis, assistir mais tarde", "pra baixo 3 vezes", "direita", "ok", "voltar". Essas frases mexem dentro do YouTube e da Netflix, porque vão como teclas pelo Bluetooth. Pelo site (iPhone e computador) isso não é possível: o Android não deixa.

### Pesquisa do YouTube na tela do projetor (v24)
O YouTube da TV não aceita receber pesquisa de fora: ele só abria na tela inicial. Agora a própria HY320 Home faz a pesquisa e mostra os vídeos numa tela dela (`remote/YoutubeResultsActivity.kt`), com miniatura, número, duração e canal. O vídeo escolhido abre direto no YouTube, coisa que o YouTube da TV sempre aceita.
- Pela voz: "Jarvis, abre o YouTube e pesquisa resenha dos amigos". Depois: "toca o primeiro", "toca o 3", "número dois".
- No controle: setas e OK em cima do vídeo.
- No site: em "Pesquisar no YouTube" aparecem os mesmos vídeos com miniatura, e um toque toca no projetor (`/api/youtube?q=` e o comando `play_video`).
- "Tocar …" continua tocando o primeiro vídeo direto, sem lista.

### Ajustes da v23
- **Microfone do YouTube:** o YouTube da TV costuma ignorar o pedido de "pesquisar" e só abre a tela inicial. Por isso, o microfone do YouTube (no app e no site) agora **toca o primeiro vídeo** do que foi falado: ação `play_youtube`, que roda fora da thread principal porque busca o vídeo na internet.
- **Assistir mais tarde:**
  - por que falhava: o Bluetooth "cochila" parado, e o "apertar" e o "soltar" do OK chegavam juntos, virando um toque curto (= reproduzir);
  - agora o app acorda a conexão antes, segura o OK por 2 s repetindo o "apertado" e solta duas vezes;
  - o celular não consegue ver a tela do YouTube, então a confirmação é o aviso "Salvo em Assistir mais tarde" do próprio YouTube; o app diz "pedido enviado", e não "feito".
- **Achar o projetor sem IP:**
  - o app guarda o código do controle quando fala com o projetor;
  - se o Wi-Fi não responder, usa a internet (Cloudflare) na hora e procura o projetor no Wi-Fi em segundo plano (`Net.call`, `Net.refreshLocal`);
  - se nunca achou, pede o **código do controle** (8 letras), não mais o IP.
- **Reconhecimento de voz:** espera 1,5 s de silêncio antes de encerrar a frase e dá preferência aos nomes dos apps do projetor e aos comandos (`EXTRA_BIASING_STRINGS`, Android 13+).
- **Visual do app:**
  - botões de baixo menores, e as setas diminuem sozinhas para caber em qualquer tela;
  - Configurações num painel roxo que sobe de baixo, com seções (Assistente, Projetor, App);
  - as outras janelas seguem o mesmo tema (`ControleDialog`).

### Controle sempre ligado, voz e reconhecimento (v22)
- **Controle sempre ligado:**
  - o serviço do controle (`RemoteService`) agora volta sozinho ao ligar o projetor e depois de cada atualização (`PackageReplacedReceiver`);
  - um vigia (`AlarmManager`) chama o serviço a cada 5 minutos;
  - se o app travar, o motivo fica em `/api/info` → `lastCrash`.
- **Entende melhor o que foi falado:**
  - o site e o app mandam até 5 opções do que o reconhecimento ouviu; o projetor escolhe a que tem o nome do assistente, verbos e nomes de apps (`VoiceCommands.best`);
  - também corrige erros comuns ("net flix", "you tube", "h d m i"…) em `fixMishearing`.
- **Voz:**
  - usa a voz mais natural do aparelho: as "Natural" do Edge, a do Google, ou no iPhone a melhor voz em português, de preferência masculina e calma;
  - responde no estilo mordomo ("Pois não, senhor."); dá para escolher a voz e como ele te chama na engrenagem;
  - a voz real do Jarvis do filme não pode ser usada: é gravação de um ator e pertence à Marvel.
- **Atualização do app do celular:** se a instalação silenciosa não responder em 15 s ou der erro (comum em Xiaomi/Poco), abre a tela normal "Instalar" do Android (`ApkProvider`). Na engrenagem também há "Baixar a versão nova pelo navegador".

### App do celular se atualiza sozinho (v17/v18)
- Ao abrir, o app HY320 Controle verifica se há versão nova no GitHub e instala sozinho. Na primeira vez, o Android pede a permissão "instalar apps desconhecidos".
- **Desde a v18:** o botão ⟳ verifica na hora, e ao lado do título aparece "App vN · atualizado ✓" ou o progresso do download.

### Atualização automática
- O projetor verifica se há versão nova 20 segundos depois de ligar, a cada 6 horas e ao voltar para a tela inicial depois de 30 minutos. Também dá para verificar na hora pelo botão ⟳.
- Quando há versão nova, aparece a tela roxa **"Nova atualização disponível!"**, com o que mudou, os botões **Instalar agora** e **Depois** e a barra de download.
- Desde a v13, quando a instalação termina, a HY320 Home se abre sozinha (veja a seção 6).

### Histórico de versões

| Versão | O que entrou |
|---|---|
| v1 | Estrutura inicial: destaques HDMI, YouTube e Netflix, grade de apps, atualizador |
| v2 | Pede ao Android para ser a tela inicial padrão |
| v3 | Atualizador sem o limite da API do GitHub (erro 403) |
| v4 | Visual mais roxo, barra de pesquisa e tela Otimizar |
| v5 | Avisa quando se atualiza e verifica com mais frequência |
| v6 | Tela própria de atualização |
| v7 | Otimizar passa a **desinstalar** (em vez de desativar) |
| v8 | Aviso de instalação aparece por cima da tela roxa |
| v9 | Destaques personalizáveis, apps ocultos, pesquisa com teclado próprio, configurações internas |
| v10 | Protetor de tela com fotos e Guardião com confirmação automática |
| v11 | Calendário, logos em tela cheia, sem a pergunta "Complete a ação usando" |
| v12 | Procura a tela escondida de Acessibilidade (não existe neste projetor) |
| v13 | Volta sozinha para a HY320 Home depois de atualizar e ao sair do protetor |
| v14 | Teste da volta automática: o aviso diz "voltou sozinho" |
| v15 | App HY320 Controle para celular Android e opção "Controle pelo celular" no projetor |
| v16 | Site de controle (iPhone/computador), voz com "Jarvis", liberação por código na tela |
| v17 | Nome do assistente personalizável, "tocar" vídeo direto, indicador Ouvindo/Fazendo/Concluído, app do celular se atualiza sozinho |
| v18 | Botão ⟳ de atualizar no app do celular |
| v19 | Site no Cloudflare com link fixo e microfone, código do controle na tela inicial |
| v20 | Código do controle vira botão: aperte OK e ele aparece grande no meio da tela |
| v21 | Site e app repaginados (animações da Barra do Wesley), pesquisa, robô liga/desliga, microfone que envia sozinho, logos de volta, "Assistir mais tarde", mouse com sensibilidade e zoom, aviso de novidades |
| v22 | Controle pela rede volta sozinho (ao ligar, depois de atualizar e vigia a cada 5 min), voz mais humana no estilo Jarvis, entende melhor o que foi falado, app do celular com plano B de atualização |
| v23 | Microfone do YouTube toca o vídeo direto, "Assistir mais tarde" mais confiável, app acha o projetor sozinho (Wi-Fi ou internet, sem IP), reconhecimento de voz melhor, botões menores e configurações no visual do app |
| v24 | "Abrir o YouTube e pesquisar …" mostra os vídeos na tela do projetor; escolha com o controle ou falando "toca o segundo"; o site mostra os vídeos com miniatura |

---

## 4. Como atualizar

### No projetor (quem usa)
1. Aperte ⟳ no topo, ou espere o aviso aparecer sozinho.
2. Na tela roxa, escolha **Instalar agora**.
3. Vai aparecer a janela do Android **"Quer instalar uma atualização para este aplicativo?"**. O foco começa em **CANCELAR**, então aperte **→ (direita)** e depois **OK** em **INSTALAR**.
4. A HY320 Home deve reabrir sozinha. Se o Android perguntar se deve usar a HY320 Home como app de início, confirme.
5. Se cair na tela antiga, abra a HY320 Home pelos Aplicativos.

### Publicar uma nova versão (quem desenvolve)
1. Faça a alteração e envie para a branch `main`, direto ou por Pull Request.
2. O GitHub Actions (`.github/workflows/build-release.yml`) faz o resto:
   - compila;
   - assina com a chave do projeto;
   - publica o Release `vN`, em que **N é o número da execução**, com o `HY320-Launcher-vN.apk` e o `version.json`.
3. O projetor lê `releases/latest/download/version.json`, vê que o número é maior e oferece a atualização.

**A mensagem do commit vira o "O que mudou" da tela de atualização.** Escreva em português simples, pensando em quem usa o projetor:

```
Título curto do que mudou

- Primeira mudança, em linguagem simples
- Segunda mudança
```

Mudanças que **não** geram versão nova:
- Commits com `[skip ci]` na mensagem.
- Alterações só dentro de `protetor/`.

### Fotos do protetor de tela
1. Envie as fotos (JPG, PNG ou WEBP) para a pasta `protetor/` pelo GitHub: *Add file › Upload files*.
2. O workflow `protetor.yml` atualiza o `protetor/lista.json` sozinho em alguns segundos.
3. O projetor baixa as novas e apaga as que foram removidas.

### Primeira instalação (projetor novo ou reinstalação)
1. Baixe o APK mais recente na aba **Releases**.
2. Copie para um pendrive e abra o arquivo no projetor pelo gerenciador de arquivos. Se pedir, permita "instalar apps desconhecidos".
3. Aperte Home no controle e escolha **HY320 Home**.

---

## 5. Quem tem acesso

| Pessoa | Acesso |
|---|---|
| WesleyMaia0 | Dono |
| flaviasacismafer | Escrita: pode alterar qualquer coisa do projeto e publicar versões |

O repositório fica numa conta pessoal, e nesse caso o GitHub só permite o acesso de escrita para colaboradores. Ele não deixa apagar o repositório, mudar as configurações ou adicionar outras pessoas. Para dar controle total, seria preciso mover o repositório para uma organização. Antes de mover, é obrigatório publicar uma versão com o novo endereço, senão o projetor para de achar atualizações.

---

## 6. Dificuldades encontradas

### Sem ADB
Sem ADB não dá para mexer no sistema por fora: não é possível remover apps de fábrica, instalar sem confirmação nem ligar permissões especiais. Tudo teve que ser feito por dentro de um app comum.

O que foi tentado:
- "Internet Adb";
- depuração USB;
- varredura de portas na rede;
- cabo USB macho-macho.

Nada funcionou.

### A tela antiga (CPTP_LAUNCHER) sempre volta
- Ele é app de sistema: não desinstala nem desativa pelo menu. Só daria com ADB, usando `pm uninstall --user 0`.
- **Causa principal:** durante uma atualização, a HY320 Home fica alguns segundos indisponível. Nesse meio tempo, o Android passa o papel de "tela inicial" para o CPTP e não devolve mais.

Tentativas, em ordem:

| Tentativa | Resultado |
|---|---|
| Aviso "app atualizado" do Android, para reabrir | O Android bloqueia apps em segundo plano de abrir telas |
| **Guardião** (serviço de Acessibilidade que vigia a tela e também confirma a janela "Instalar") | O projetor **não tem** a tela de Acessibilidade, então não dá para ligá-lo. Um app não pode se ligar sozinho. |
| "Sobrepor a outros apps" | A tela também não existe neste projetor |
| **v13:** o resultado da instalação passou a ser entregue pelo próprio Android a uma tela da HY320 Home, que tem permissão para abrir | **Em teste com a atualização v13 → v14** |
| **v13:** o protetor de tela abre a HY320 Home ao apertar uma tecla | Funciona quando "HY320 Home: fotos" é o protetor escolhido |

Depois que a HY320 Home reabre, ela pede ao Android para voltar a ser a tela inicial padrão.

### A janela "Instalar" do Android
- Ela é do sistema: nenhum app consegue mudar o visual dela nem escondê-la.
- A instalação silenciosa foi pedida ao Android, que ignorou.
- O único jeito de pular a janela seria o Guardião (Acessibilidade), que não existe aqui. Por isso ela continua aparecendo e precisa de **→ e OK**.

### Outros problemas resolvidos
- **Erro 403 ao atualizar:** o limite da API do GitHub era de 60 consultas por hora. Resolvido lendo o arquivo `version.json` direto do Release.
- **"Já está na versão mais atual"** mesmo havendo versão nova: a verificação ficou mais frequente e passou a avisar quando a versão muda.
- **Barra de pesquisa "piscando":** o texto de status mudava a largura dela. O status foi para uma pílula por cima da tela.
- **HDMI aparecendo duas vezes:** o app de HDMI do fabricante saiu da grade quando o cartão HDMI está nos destaques.
- **Voltar das configurações caía na tela antiga:** as telas do sistema agora abrem dentro da HY320 Home.
- **"Complete a ação usando 2 apps":** a HY320 Home escolhe sozinha o app de configurações do Android TV.
- **Logos com "quadrado dentro de quadrado":** o cartão agora usa a cor de fundo do ícone, com só a logo no meio.

---

## 7. Pendências

1. **Confirmar o teste da v14:** a volta automática depois de atualizar.
2. **Otimização mais profunda:**
   - revisar o "Limite de processos em segundo plano", que está em "Sem processos em segundo plano";
   - ajustar as animações para 0,5x;
   - desativar apps de fábrica que não são usados.
3. **Loja de apps:** o **Aurora Store** (baixa do Google Play sem conta) e o **F-Droid** já estão baixados. Falta instalar no projetor. A Netflix pode não reproduzir, porque o aparelho não é certificado.
4. **HDMI caindo:** suspeita do limite de processos em segundo plano matando o app de HDMI. Testar com "Limite padrão".
5. **Feriados estaduais e municipais** no calendário: falta saber a cidade.
6. **Com um cabo USB de dados**, daria para usar ADB para:
   - remover de vez o CPTP_LAUNCHER e o ClearMemory;
   - instalar atualizações sem a janela do Android.

---

## 8. Estrutura do código

App Android em Kotlin, com Views comuns (sem Compose), `minSdk 28` e `targetSdk 33`. Não precisa de Android Studio: o GitHub compila.

| Arquivo (em `app/src/main/java/com/hy320/launcher/`) | O que faz |
|---|---|
| `MainActivity.kt` | A tela inicial: destaques, grade, barra superior, verificação de atualização |
| `FeaturedAdapter.kt`, `LogoArt.kt` | Cartões de destaque e logos em tela cheia |
| `AppsAdapter.kt`, `AppRepository.kt`, `AppEntry.kt` | Grade e leitura dos apps instalados |
| `AppMenu.kt`, `HomePrefs.kt` | Menu do "segurar OK"; destaques fixados e apps ocultos |
| `HdmiLauncher.kt` | Encontra o app de HDMI do fabricante |
| `SearchActivity.kt` | Pesquisa com teclado próprio |
| `HiddenAppsActivity.kt` | Apps ocultos |
| `SettingsActivity.kt`, `SystemScreens.kt` | Configurações e atalhos para telas do sistema |
| `OptimizeActivity.kt` | Tela Otimizar |
| `CalendarActivity.kt`, `Holidays.kt` | Calendário e feriados |
| `PhotoDream.kt`, `PhotoSource.kt` | Protetor de tela e fotos (pendrive e GitHub) |
| `Updater.kt`, `UpdateInstaller.kt`, `UpdateActivity.kt` | Verifica, baixa e instala atualizações |
| `InstallStatusActivity.kt` | Recebe o resultado da instalação e reabre a HY320 Home |
| `DefaultHome.kt` | Pede ao Android para ser a tela inicial padrão |
| `HomeGuardService.kt` | Guardião (Acessibilidade): pronto, mas sem como ligar neste projetor |
| `res/` | Layouts, cores (`values/colors.xml`), ícones e textos |
| `controle/` | App do celular (HY320 Controle): `Hid.kt` (Bluetooth), `MainActivity.kt` (botões), `TouchpadView.kt` (mouse) |
| `.github/workflows/build-release.yml` | Compila e publica as versões (projetor e celular) |
| `.github/workflows/protetor.yml` | Atualiza a lista de fotos do protetor |

---

## 9. Chave de assinatura e segurança

- Todo APK é assinado com a chave do projeto. O Android **recusa** atualizações assinadas com outra chave, então ninguém de fora consegue mandar uma versão falsa para o projetor.
- A chave **não fica no repositório**. Ela está nos *Secrets* do GitHub (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), e o dono guarda uma cópia de segurança fora do GitHub.
- **Se a chave for perdida, o projetor não aceita mais atualizações.** Seria preciso desinstalar e instalar de novo pelo pendrive.
- Nunca colocar senhas, chaves ou arquivos `.jks`/`.p12` no repositório. O `.gitignore` já bloqueia esses arquivos.

---

## 10. Solução rápida de problemas

| Problema | O que fazer |
|---|---|
| Caiu na tela antiga | Abrir a HY320 Home pelos Aplicativos. Ela pede para voltar a ser a padrão. |
| ⟳ diz que já está na versão mais atual | Esperar 1 ou 2 minutos depois de publicar e tentar de novo |
| A atualização não instala | Na janela do Android, apertar → e OK em INSTALAR (o foco começa em CANCELAR) |
| O protetor não mostra fotos | Conferir a permissão do pendrive e a pasta `HY320`, ou usar "Baixar fotos do GitHub agora" |
| A compilação falhou no GitHub | Abrir a aba **Actions**, ver o erro, corrigir e enviar de novo. Nenhuma versão é publicada enquanto falhar. |
