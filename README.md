# QuackShot Recomp
<p align="center">
  <img src="ico.png" alt="QuackShot Genesis Recomp" width="180" />
</p>

# QuackShot Starring Donald Duck — Genesis Recomp (Android & Native)

Projeto de recompilação estática nativa do jogo **QuackShot Starring Donald Duck** (Sega Genesis / Mega Drive) para execução de altíssimo desempenho em plataformas nativas (Linux x86_64 e Android ARM64), integrando subsistemas modernos de renderização, áudio fiel de hardware, suporte a controles e conectividade com RetroAchievements.

---

## 📌 O que é este projeto?

Diferente de um emulador tradicional (que interpreta byte a byte das instruções do Motorola 68000 a cada ciclo), este projeto utiliza o framework de **Recompilação Estática (Genesis Recomp)**:

1. O binário original da ROM do Mega Drive é analisado e transladado estaticamente para código C nativo otimizado.
2. As rotinas do jogo rodam como código de máquina nativo da arquitetura do processador hospedeiro (x86_64 ou ARM64/AArch64), eliminando overhead massivo de emulação de CPU.
3. Os periféricos do console (VDP/GPU, Chips de Áudio, Barramento e Controles) são recriados em módulos de runtime dedicados e de altíssima fidelidade.

---

## ⚙️ Arquitetura e Como Funciona

### 1. CPU (Processamento Principal e de Som)
- **Motorola 68000 (Código Nativo Recompilado)**:
  - Todo o código assembly do 68000 do jogo foi convertido previamente em funções C compiladas nativamente.
  - Implementa um fallback por interpretador rápido apenas caso haja saltos indiretos não resolvidos em tempo de análise estática.
  - Sincronização de ciclos do barramento e temporizadores fiéis ao clock original de ~7.67 MHz do Mega Drive.
- **Zilog Z80 (Coprocessador de Som)**:
  - Runtime dedicado e recompilador/interpretador de instruções Z80 para o driver de som original SMPS/GEMS da Sega.
  - Comunicação via banco de memória e controle de interrupção (Z80 bus request/reset).

---

### 2. GPU / Vídeo (VDP - Video Display Processor)
- **Genesis VDP Emulado em Tempo Real**:
  - Reprodução exata dos planos de renderização: **Plano A**, **Plano B**, **Window Plane** e camada de **Sprites**.
  - Suporte completo a scroll horizontal e vertical linha por linha (Line Scroll e Cell Scroll).
  - Gestão de VRAM (64 KB), CRAM (paletas de cores com suporte a Shadow e Highlight) e VSRAM.
  - Renderização direta por linha de varredura (scanline rasterization) garantindo suporte a efeitos de raster e divisão de tela.
- **Renderização e Apresentação no Host**:
  - **Linux / Desktop**: Integração via SDL2 / OpenGL.
  - **Android**: Renderização direta de alta performance via `ANativeWindow` nativo (eliminando bridges lentas de bitmap e renderizando os frames diretamente na superfície do Android).
  - Módulo integrado para dump e substituição de texturas em alta definição (`vdp_dumper`).

---

### 3. Áudio (Chips de Som Fiéis)
O subsistema de som reproduz com exatidão a assinatura sonora clássica do Mega Drive:
- **Yamaha YM2612 (OPN2)**:
  - Síntese FM com 6 canais e 4 operadores por canal.
  - Canal 6 com suporte a DAC PCM direto para vozes e efeitos de percussão digitalizados.
  - Emulação precisa baseada no núcleo `ymfm` / `fm_shadow`.
- **Texas Instruments SN76489 (PSG)**:
  - 3 canais de onda quadrada + 1 canal de ruído branco (Noise Channel).
- **Mixer e DSP Host**:
  - Mixagem dos fluxos FM e PSG em formato estéreo de 16 bits.
  - Suporte a filtros passa-baixa nativos do hardware original (ou modo bypass de alta definição).
  - Pacing e buffer de áudio adaptativo para evitar estalos e latência.

---

### 4. Input (Entrada e Controles)
- **Mapeamento de Controles do Mega Drive**:
  - D-Pad (Cima, Baixo, Esquerda, Direita).
  - Botões A, B, C, Start e suporte a layouts estendidos (X, Y, Z, Mode).
- **Entrada no Android**:
  - Integração com telas sensíveis ao toque e gamepads físicos Bluetooth/USB (Android InputManager e eventos nativos de KeyEvent/MotionEvent).
- **Desktop**:
  - Detecção dinâmica de controles compatíveis com SDL GameController API e suporte a teclado remapeável via `settings.ini`.

---

## 🌟 Recursos Integrados no Projeto

- **Portabilidade Total**:
  - Suporte para compilação nativa em Linux Desktop (x86_64).
  - Pacote Android completo (ARM64-v8a) distribuído em formato APK direto, sem necessidade de dependências pesadas de emulação externa.
- **Tela de Título Customizada**:
  - Interface nativa com layout refinado para inicialização direta do jogo ou login em serviços online.
- **Integração com RetroAchievements (RA)**:
  - Sistema de login e persistência de credenciais para desbloqueio de troféus e conquistas em tempo real durante a jogatina.
- **Carregador Automático de ROM**:
  - Extração e montagem automática dos dados do jogo embutidos no APK (`RomLoader`), permitindo execução *out-of-the-box*.
- **Estrutura de Mods e Dumps de Texturas**:
  - Suporte a dump de tiles/paletas para customizações gráficas e modding visual.
