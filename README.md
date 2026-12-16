# Sonic 3 Port (Mega Drive / Genesis para Android)

App Android em Kotlin que roda ROMs de Mega Drive/Genesis com o núcleo **Genesis Plus GX** (libretro).
Funciona com qualquer versão de Sonic 3: Sonic 3, Sonic & Knuckles, Sonic 3 & Knuckles (lock-on) e as de outras regiões/idiomas (japonesa, coreana, alemã...).
O app **não vem com nenhuma ROM**: você importa a sua.

## Como compilar pelo GitHub (sem Android Studio)
1. Crie um repositório no GitHub e envie TODOS os arquivos desta pasta (inclusive `.github` e `app/sonic.keystore`).
2. Vá na aba **Actions** do repositório. O workflow "Compilar APK" roda sozinho a cada envio (ou clique em *Run workflow*).
3. Quando terminar (uns 5 a 10 min), abra a execução e baixe o artefato **Sonic3Port-release** (o `.apk` está dentro).
4. Instale o APK no celular. As versões novas instalam **por cima** da antiga, sem desinstalar, porque a assinatura é sempre a mesma.

O workflow baixa o núcleo Genesis Plus GX direto do site da libretro durante a compilação.

## Funções
- ROMs `.md .bin .gen .smd .zip`; biblioteca com várias ROMs; leitura automática do nome/região do cabeçalho
- Juntar **Sonic & Knuckles (2 MB) + Sonic 3 (2 MB)** na ROM completa de 4 MB
- Save em bateria (SRAM) automático, 8 slots de save state com miniatura + estado automático ("Continuar")
- Rebobinar (segurar REW ou L2), avanço rápido (2x a 6x), câmera lenta (0.5x)
- Filtros: nítido, suave, scanlines e CRT; proporção 4:3, pixel perfeito, escala inteira ou esticar
- Controles de toque: mover e redimensionar cada botão (modo paisagem e retrato separados), opacidade, tamanho, vibração, diagonais, botões X/Y/Z, controle de 6 botões
- Controle físico (Bluetooth/USB) e teclado, com mapeamento de botões; 2 controles = jogadores 1 e 2
- Trapaças (Game Genie / Action Replay), captura de tela, região forçada, remover limite de sprites, volume

## Atalhos no controle físico
Botão Xbox/Home = abrir menu, L2 = rebobinar, R2 = avanço rápido.

## Licenças
O núcleo Genesis Plus GX tem licença própria (uso não comercial). Respeite as licenças do núcleo ao distribuir o app.
