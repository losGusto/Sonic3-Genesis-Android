# 🦔 Sonic 3 Genesis Android

**Jogue Sonic 3 (e qualquer jogo de Mega Drive / Genesis) no seu celular Android**, com tela bonita, controles na tela editáveis, save state, rebobinar, trapaças e um monte de efeitos de imagem.

> 🇺🇸 English version: [README.en.md](README.en.md)

> ⚠️ **O app não vem com jogo nenhum.** Você usa a **sua própria ROM**, tirada do seu cartucho original. Veja a seção [Sobre ROMs](#-sobre-roms-leia-isto).

---

## 😮 Calma, não é complicado

A parte "difícil" é só **gerar o app (APK)** uma vez, e o próprio GitHub faz isso por você, de graça, sem Android Studio e sem computador (dá para fazer só pelo celular).

**Resumão em 3 passos:**

1. **Copie este repositório** para a sua conta (botão **Fork**).
2. **Mande o GitHub compilar:** aba **Actions → Compilar APK e publicar release → Run workflow**.
3. **Baixe o `.apk`** na aba **Releases**, instale, escolha a sua ROM e toque em **JOGAR**.

Tem passo a passo com explicação logo abaixo. 👇

---

## ✨ O que tem no app

### 🎮 Jogar
- Tela inicial simples: um botão só. Sem ROM ele diz **ESCOLHER ROM**; com ROM ele vira **▶ JOGAR**.
- **Tocar** no botão joga. **Segurar** o botão abre "Trocar ROM" e "Apagar ROM e saves".
- Botão **Continuar de onde parei** (aparece quando existe um estado automático).
- Aceita ROMs `.md`, `.bin`, `.gen`, `.smd` e `.zip` (o app abre o zip sozinho).
- Funciona com **qualquer versão** de Sonic 3: Sonic 3, Sonic & Knuckles, Sonic 3 & Knuckles e as versões de outras regiões. Funciona também com outros jogos de Mega Drive.
- Funciona em pé (retrato) e deitado (paisagem).

### 💾 Saves
- **Save do próprio jogo** (bateria/SRAM) automático.
- **8 slots de save state** com miniatura e data, **save rápido/carregar rápido** e **estado automático ao sair**.

### ⏪ Tempo
- **Rebobinar com linha do tempo:** toque em ◀◀ (ou **L2**) e o jogo para. Aparece uma barra onde você **volta, avança e arrasta para qualquer ponto**, em câmera lenta se quiser. Quando achar o momento, toque em **PARAR E JOGAR DAQUI**.
- **Avanço rápido** de 2x a 6x (botão ▶▶ ou **R2**).
- **Velocidade do jogo** de 0.5x (câmera lenta) a 4x, com o som acompanhando até 2x.

### 🖼️ Imagem e efeitos
- **7 filtros:** nítido, suave, pixel nítido sem serrilhado, scanlines, CRT, LCD e fliperama (Trinitron).
- **Efeitos:** curvatura de tubo, vinheta, brilho nas luzes (glow), desalinhamento RGB, chuvisco de VHS, rastro de movimento, brilho, contraste e saturação.
- **Cores:** preto e branco, sépia, Game Boy verde, invertido e noturno.
- **11 predefinições prontas** (TV de tubo, fliperama, LCD portátil, Game Boy, VHS retrô, preto e branco, sépia e mais): um toque e pronto.
- **Filtro de TV NTSC** do próprio emulador (composite, S-Video, RGB) e opção de mostrar as bordas da imagem.
- Proporção 4:3, pixel perfeito, escala inteira ou esticar.
- Contador de **FPS** e trava da tela em **60 Hz** (evita soluços em celulares de 90/120 Hz).

### 🔊 Som
- Volume, mudo, mono/estéreo.
- Escolha do chip de som FM (MAME ou Nuked, mais fiel).
- Volume separado da **música** e dos **efeitos**, e filtro passa-baixa estilo Mega Drive modelo 1.
- Tela **Informações de som** (no menu do jogo) para descobrir problemas.

### 🕹️ Controles
- **Direcional redondo** com cruz dentro (fixo ou **flutuante**, que aparece onde você toca), com diagonais e zona morta ajustável.
- **Um botão de pulo** (no Sonic 3 todos os botões A/B/C pulam, então um só basta).
- Botões **Start**, **SUPER**, **Menu**, **Rebobinar**, **Avançar** e (opcional) **Salvar/Carregar rápido** na tela.
- **Botão SUPER ⚡:** aperta o pulo duas vezes por você, que é o que o Sonic 3 pede para virar **Super Sonic** (precisa das 7 esmeraldas do caos e de 50 anéis).
- **Editar controles:** arraste e mude o tamanho de cada botão (retrato e paisagem separados).
- Tamanho geral, opacidade, vibração e **modo canhoto**.
- **Controle físico** (Bluetooth/USB) e teclado, com **mapeamento de botões**. O 1º controle é o jogador 1 e o 2º é o jogador 2.
- Opção de **esconder os botões na tela** quando você usa controle físico.

### 🧰 Extras
- **Trapaças** (Game Genie e Action Replay).
- **Captura de tela** (salva em Imagens/Sonic3Port).
- Região forçada (EUA, Europa, Japão), remover limite de sprites (menos piscadas).

---

## 📲 Como instalar (passo a passo)

Escolha o caminho que combina com você.

### Caminho A: Fork (o mais fácil, dá para fazer só pelo celular)

<details>
<summary><b>👉 Clique aqui para ver o passo a passo</b></summary>

1. Entre no GitHub e **faça login** (ou crie uma conta grátis).
2. Abra a página deste repositório e toque em **Fork** (canto superior) → **Create fork**. Agora existe uma cópia na sua conta.
3. Na **sua cópia**, abra a aba **Actions**.
4. O GitHub avisa que os workflows de forks vêm desligados. Toque em **"I understand my workflows, go ahead and enable them"** (entendo, pode ativar).
5. Do lado esquerdo, toque em **Compilar APK e publicar release**.
6. Toque em **Run workflow** (botão à direita). Deixe tudo como está e toque no **Run workflow** verde.
7. Espere uns **5 a 10 minutos**. Uma bolinha amarela vira ✅ verde quando terminar. (Se ficar ❌ vermelha, veja [Deu erro na compilação](#-deu-erro-na-compilação).)
8. Volte para a página inicial da sua cópia e toque em **Releases** (lado direito, ou no menu "Code"). Abra a release **Sonic 3 Port (última versão)** e baixe o arquivo **`Sonic3Port.apk`**.

</details>

### Caminho B: Tenho o projeto em arquivo .zip

<details>
<summary><b>👉 Clique aqui para ver o passo a passo</b></summary>

1. Crie um repositório novo no GitHub (**New repository**), por exemplo com o nome `sonic3-genesis-android`.
2. Envie **todos os arquivos e pastas** do zip, **inclusive a pasta `.github`** (pasta que começa com ponto) e o arquivo `app/sonic.keystore`.
   - No **computador** é só arrastar a pasta para a página do repositório (**Add file → Upload files**).
   - No **celular** o upload de pastas pelo site é chato. Se for o seu caso, peça a alguém para enviar, ou use o **Caminho A** (Fork).
3. Depois siga os passos 3 a 8 do Caminho A.

</details>

### Instalar o APK no celular

<details>
<summary><b>👉 Clique aqui para ver o passo a passo</b></summary>

1. Abra o arquivo **`Sonic3Port.apk`** que você baixou (na notificação de download ou no app **Arquivos → Downloads**).
2. O Android vai avisar que o app vem de fora da Play Store. Toque em **Configurações** e ative **"Permitir desta fonte"** (também chamado de *Instalar apps desconhecidos* ou *Fontes desconhecidas*) para o navegador ou gerenciador de arquivos que você usou.
3. Volte e toque em **Instalar**.
4. Se aparecer o aviso do **Play Protect** ("app não verificado"), toque em **Instalar mesmo assim**. É normal para apps que não estão na Play Store.

**Atualizar:** instale a versão nova **por cima** da antiga, sem desinstalar. Seus saves ficam guardados. (Se desinstalar o app, os saves são apagados.)

</details>

---

## 🎲 Primeiro jogo

1. Abra o app e toque em **ESCOLHER ROM**.
2. Procure o arquivo da sua ROM e selecione.
3. Toque em **▶ JOGAR**.
4. Para abrir o menu durante o jogo, toque no botão **II** (ou no botão Voltar do celular, ou no botão Xbox/Home do controle).

---

## 🧩 Tutoriais das coisas "difíceis"

<details>
<summary><b>🕹️ Mudar a posição e o tamanho dos botões na tela</b></summary>

1. Durante o jogo, abra o menu (botão **II**).
2. Toque em **Editar controles**.
3. **Arraste** cada botão para onde quiser.
4. Para mudar o tamanho de um botão: **toque nele** (aparece um círculo tracejado) e use **+** e **−** na barra de baixo.
5. Toque em **Concluído**. O layout de **paisagem** e o de **retrato** são guardados separadamente.
6. Errou? **Restaurar** volta ao padrão.

Dica: em **Configurações → Controles na tela** você também muda o tamanho geral, a opacidade, o **modo canhoto** e o **direcional flutuante**.

</details>

<details>
<summary><b>🎮 Usar controle físico (Bluetooth ou cabo)</b></summary>

1. Conecte o controle ao celular (pareie por Bluetooth ou ligue por cabo OTG).
2. Abra o jogo e aperte qualquer botão: ele já funciona.
3. **Padrão (controle estilo Xbox):** X = pulo (A), A = pulo (B), B = pulo (C), Start = Start, Select = Mode. O botão **Xbox/Home** abre o menu, **L2** abre o rebobinar e **R2** avança rápido.
4. **Teclado:** setas ou WASD para andar, J / K / L para pular, Enter = Start, Tab = Mode.
5. Para trocar os botões: **Configurações → Controle físico → Mapear botões do controle** e siga as instruções na tela.
6. O **segundo controle** vira o **jogador 2** automaticamente.
7. Quer esconder os botões da tela quando usar controle? Ative **Esconder botões ao usar controle físico** (tocar na tela mostra de novo).

</details>

<details>
<summary><b>💾 Usar save state, rebobinar e save rápido</b></summary>

- **Salvar estado / Carregar estado:** menu do jogo → escolha um dos 8 slots (cada um mostra a miniatura e a data).
- **Save rápido:** ative **Mostrar botões de salvar/carregar rápido** em **Configurações → Controles na tela** e use os botões SALVAR e CARREGAR na tela. Também dá para usar pelo menu → **Salvar / carregar rápido**.
- **Continuar de onde parei:** ao sair do jogo, o app guarda um estado automático (dá para desligar em Configurações). Na tela inicial aparece o botão **Continuar de onde parei**.
- **Rebobinar:** veja o tutorial logo abaixo. Dá para desligar em **Configurações → Jogo**, se o seu celular for fraco.

</details>

<details>
<summary><b>⏪ Rebobinar e avançar no tempo (linha do tempo)</b></summary>

1. Durante o jogo, toque no botão **◀◀** (ou aperte **L2** no controle). O jogo **para** e aparece a barra de rebobinar.
2. Para **voltar**: toque em **◀** (volta sozinho, devagar). Para **avançar**: toque em **▶**. **⏸** pausa onde estiver.
3. **⏮** e **⏭** andam **um passinho** para trás ou para a frente (cada passo são 3 quadros).
4. Arraste a **barra** para pular direto para qualquer momento. A etiqueta mostra quantos segundos atrás você está.
5. O botão da direita muda a **velocidade** (0.25x, 0.5x, 1x, 2x). Começa em 0.5x para dar para ver o que acontece.
6. Achou o ponto certo? Toque em **■ PARAR E JOGAR DAQUI**. O jogo continua exatamente desse momento (o que vinha depois é descartado).
7. No **controle**: esquerda/direita andam no tempo, e qualquer botão de ação (ou L2 de novo) = parar e jogar.

O histórico fica guardado de forma compacta (até 96 MB), então dá para voltar bastante tempo. Ele começa vazio sempre que você abre o jogo.

</details>

<details>
<summary><b>⚡ Virar Super Sonic com o botão SUPER</b></summary>

1. Para virar Super Sonic no Sonic 3 você precisa ter as **7 esmeraldas do caos** e pelo menos **50 anéis**.
2. Aí, no jogo, você pula e aperta o pulo **de novo no ar**. O botão **SUPER ⚡** faz isso sozinho com um toque só.
3. Não gostou do botão? Desligue em **Configurações → Controles na tela → Mostrar botão SUPER**, ou mude a posição dele em **Editar controles**.

</details>

<details>
<summary><b>🎨 Mudar o visual da imagem (CRT, VHS, Game Boy...)</b></summary>

- **Jeito rápido:** menu do jogo → **Predefinições de imagem** e escolha (ex.: *TV de tubo (CRT)*, *VHS retrô*, *Game Boy*).
- **Jeito detalhado:** **Configurações → Efeitos de tela** e mexa nos controles deslizantes (curvatura, vinheta, glow, chuvisco, brilho...).
- **Filtro NTSC:** **Configurações → Imagem do núcleo (emulador)**. Dá aquele "borrado de cabo composite" de TV antiga.
- Mudou tudo e se perdeu? Escolha a predefinição **Padrão (suave)**.

</details>

<details>
<summary><b>🧪 Usar trapaças (cheats)</b></summary>

1. Menu do jogo → **Trapaças (cheats)** → **Adicionar**.
2. Digite um **nome** (qualquer um) e o **código**:
   - **Game Genie:** no formato `XXXX-XXXX`
   - **Action Replay:** no formato `XXXXXX:XXXX`
3. Toque em **Salvar**. O código já entra ligado.
4. Para ligar/desligar, marque ou desmarque na lista e toque em **Aplicar**.
5. Os códigos valem por jogo e ficam salvos.

Os códigos você encontra em sites de códigos de Game Genie / Action Replay (o app não traz códigos prontos).

</details>

<details>
<summary><b>🐢 O jogo está travando ou o som estourando</b></summary>

1. Em **Configurações → Vídeo**, ative **Mostrar FPS na tela**. O normal é **perto de 60**.
2. Deixe **Travar a tela em 60 Hz** ligado.
3. Confira se a **Velocidade do jogo** está em **1x** (menu do jogo → Velocidade). Velocidades acima de 1x deixam o jogo mais rápido de propósito.
4. Celular fraco? Desligue o **Rebobinar** (Configurações → Jogo) e os efeitos pesados (glow, rastro de movimento, curvatura).
5. Fone **Bluetooth** tem um pequeno atraso natural no som. Isso é do fone, não do app.

</details>

<details>
<summary><b>🔇 Está sem som</b></summary>

1. Veja o **volume de mídia** do celular.
2. Em **Configurações → Áudio**, confira se **Mudo** está desligado e o **Volume** não está no zero.
3. Abra o menu do jogo → **Informações de som**. Se "Amostras geradas pelo núcleo" **sobe**, o emulador está gerando som e o problema está no celular. Se **não sobe**, abra um problema (issue) aqui no GitHub com esse texto.

</details>

<details>
<summary><b>🛠️ Compilar no computador (para quem usa Android Studio)</b></summary>

O repositório **não inclui** o núcleo do emulador (arquivo `.so`). Ele é baixado durante a compilação pelo GitHub. Se for compilar localmente:

1. Baixe o núcleo Genesis Plus GX para Android, para **arm64-v8a** e **armeabi-v7a**, em `https://buildbot.libretro.com/nightly/android/latest/<ABI>/genesis_plus_gx_libretro_android.so.zip`.
2. Descompacte e salve cada um como `app/src/main/jniLibs/<ABI>/libgpgx_libretro.so`.
3. Abra o projeto no Android Studio e rode `assembleRelease`, ou use o Gradle 8.5 com JDK 17.

</details>

---

## 🔧 Deu erro na compilação?

<details>
<summary><b>👉 O que fazer</b></summary>

1. Na aba **Actions**, toque na execução ❌ e depois no passo que ficou vermelho (geralmente **Compilar (release)**).
2. Role o log até achar a linha **"What went wrong"**. É ela que explica o motivo.
3. Erros de **"Could not resolve..."** ou **"Could not GET..."** costumam ser internet instável do GitHub. O workflow já tenta **3 vezes** sozinho. Se falhar mesmo assim, toque em **Re-run all jobs**.
4. Se o erro for outro, copie as linhas do "What went wrong" e abra uma **issue** aqui no repositório.

</details>

---

## ❓ Perguntas frequentes

**Isso é legal?** O app é um programa de emulação e não contém jogos. Você só pode usar ROMs que **você mesmo tirou de cartuchos que possui**. Veja [Sobre ROMs](#-sobre-roms-leia-isto).

**Posso jogar outros jogos de Mega Drive?** Sim. O app foi pensado para o Sonic 3, mas roda outros jogos de Mega Drive/Genesis.

**Por que só uma ROM na tela inicial?** Para ficar simples: escolher, jogar e pronto. Ao trocar de ROM, os saves da anterior ficam guardados (se escolher a mesma de novo, eles voltam).

**O app junta o Sonic & Knuckles com o Sonic 3?** Não. Para o jogo completo (Sonic 3 & Knuckles) use a ROM **já combinada** (a de 4 MB).

**Dá para fazer backup dos saves?** Ainda não há exportar/importar. Os saves ficam dentro do app: atualizar por cima mantém, desinstalar apaga.

**Funciona em iPhone?** Não, é só Android.

**Tem online/multiplayer pela internet?** Não. Dá para jogar em dois com **dois controles** no mesmo celular.

**Por que o APK pede "fonte desconhecida"?** Porque ele não vem da Play Store, você mesmo gerou pelo GitHub.

---

## 🔑 Aviso sobre a assinatura do app

Este repositório inclui um arquivo de assinatura (`app/sonic.keystore`) com senha pública. Isso é de propósito: assim **toda versão nova instala por cima da anterior**. Para uso pessoal está ótimo. Se você for **publicar o seu app para outras pessoas**, crie a sua própria chave e troque a senha no `app/build.gradle.kts`.

---

## 📜 Sobre ROMs (leia isto)

- Este projeto **não inclui, não distribui e não ajuda a baixar ROMs ou jogos**.
- Use apenas cópias dos jogos que **você possui** (por exemplo, extraídas do seu cartucho com um dumper de cartuchos).
- *Sonic the Hedgehog*, *Sega*, *Mega Drive* e *Genesis* são marcas dos seus respectivos donos. Este projeto **não tem ligação** com a Sega.

## 🙏 Créditos

- **Genesis Plus GX**, emulador de Mega Drive/Genesis por Eke-Eke e colaboradores, usado via **libretro**. O núcleo é baixado na compilação e tem **licença própria (uso não comercial)**. Respeite-a ao distribuir.
- O código do app (Kotlin e C++) é de quem mantém este repositório.

## 🗂️ Como o projeto é organizado

| Pasta / arquivo | O que é |
|---|---|
| `app/src/main/java/.../` | Código do app em Kotlin (telas, controles, menus, áudio) |
| `app/src/main/cpp/bridge.cpp` | Ponte em C++ que conversa com o núcleo do emulador (libretro) |
| `app/src/main/res/` | Visual: textos, cores, estilos e configurações |
| `.github/workflows/build.yml` | A "receita" que o GitHub usa para compilar e publicar o APK |
| `app/sonic.keystore` | Chave de assinatura (veja o aviso acima) |
