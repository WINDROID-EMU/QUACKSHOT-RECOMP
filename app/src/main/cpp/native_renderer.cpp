#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/log.h>
#include <stdint.h>
#include <string.h>
#include <stdlib.h>
#include <pthread.h>
#include <unistd.h>

#include "native_audio.h"

// Inclusões dos headers do Runner / Machine Genesis
extern "C" {
#include "video/genesis_machine.h"
#include "video/genesis_vdp.h"
#include "video/genesis_bus.h"
#include "audio/mixer.h"
#include "glue.h"
#include "game_spec.h"

// Declarações externas do glue.c
extern void glue_reset_frame_sync(void);
extern void glue_run_game_frame(void);
extern void glue_service_vblank(void);
extern uint8_t g_ram[0x10000];
}

#include <time.h>

#define LOG_TAG "NativeRenderer"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static inline uint64_t get_time_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000000000ULL + ts.tv_nsec;
}

// Sistema de Save Nativo Quackshot
#define QUACKSHOT_SAVE_MAGIC 0x51554143 // "QUAC"
#define QUACKSHOT_SAVE_VERSION 1

#pragma pack(push, 1)
typedef struct {
    uint32_t magic;
    uint32_t version;
    uint32_t timestamp;
    uint16_t stage;        // RAM 0x8F34
    uint16_t health;       // RAM 0x8F96
    uint16_t lives;        // RAM 0x8F98
    uint16_t checkpoint_x; // RAM 0x8FB8
    uint16_t checkpoint_y; // RAM 0x8FBA
    uint16_t checkpoint_mask; // RAM 0x8FB0
    uint8_t  flag_planted; // RAM 0xEE5C
    uint8_t  flags_ee[0x100]; // 0xEE00 - 0xEEFF (Quest items, flags de fase)
    uint8_t  ram_8f[0x100];   // 0x8F00 - 0x8FFF (Estado do jogador, inventário, armas)
    uint32_t checksum;
} QuackshotNativeSave;
#pragma pack(pop)

static char g_save_path[512] = {0};
static volatile int g_request_continue = 0;
static uint8_t g_last_ee5c = 0;

static uint32_t calculate_save_checksum(const QuackshotNativeSave* save) {
    const uint8_t* p = (const uint8_t*)save;
    size_t len = offsetof(QuackshotNativeSave, checksum);
    uint32_t crc = 0x811c9dc5;
    for (size_t i = 0; i < len; ++i) {
        crc ^= p[i];
        crc *= 0x01000193;
    }
    return crc;
}

static void save_quackshot_native_state(void) {
    if (g_save_path[0] == '\0') return;

    QuackshotNativeSave save;
    memset(&save, 0, sizeof(save));
    save.magic = QUACKSHOT_SAVE_MAGIC;
    save.version = QUACKSHOT_SAVE_VERSION;
    save.timestamp = (uint32_t)time(NULL);

    save.stage = ((uint16_t)g_ram[0x8F34] << 8) | g_ram[0x8F35];
    save.health = ((uint16_t)g_ram[0x8F96] << 8) | g_ram[0x8F97];
    save.lives = ((uint16_t)g_ram[0x8F98] << 8) | g_ram[0x8F99];
    save.checkpoint_x = ((uint16_t)g_ram[0x8FB8] << 8) | g_ram[0x8FB9];
    save.checkpoint_y = ((uint16_t)g_ram[0x8FBA] << 8) | g_ram[0x8FBB];
    save.checkpoint_mask = ((uint16_t)g_ram[0x8FB0] << 8) | g_ram[0x8FB1];
    save.flag_planted = g_ram[0xEE5C];

    memcpy(save.flags_ee, &g_ram[0xEE00], 0x100);
    memcpy(save.ram_8f, &g_ram[0x8F00], 0x100);

    save.checksum = calculate_save_checksum(&save);

    FILE* f = fopen(g_save_path, "wb");
    if (f) {
        fwrite(&save, 1, sizeof(save), f);
        fclose(f);
        LOGI(">>> AUTOSAVE NATIVO CONCLUÍDO! Salvo em: %s (Stage=%u, Health=%u, Lives=%u, Flag=%u)",
             g_save_path, save.stage, save.health, save.lives, save.flag_planted);
    } else {
        LOGE("Falha ao salvar save nativo em %s", g_save_path);
    }
}

static int load_quackshot_native_state(void) {
    if (g_save_path[0] == '\0') return 0;

    FILE* f = fopen(g_save_path, "rb");
    if (!f) {
        LOGI("Nenhum save nativo encontrado em %s", g_save_path);
        return 0;
    }

    QuackshotNativeSave save;
    size_t read_bytes = fread(&save, 1, sizeof(save), f);
    fclose(f);

    if (read_bytes != sizeof(save) || save.magic != QUACKSHOT_SAVE_MAGIC) {
        LOGE("Save nativo corrompido ou formato incompatível.");
        return 0;
    }

    if (save.checksum != calculate_save_checksum(&save)) {
        LOGE("Checksum do save nativo inválido!");
        return 0;
    }

    // Restaura o progresso nativo na WRAM do Genesis
    memcpy(&g_ram[0xEE00], save.flags_ee, 0x100);
    memcpy(&g_ram[0x8F00], save.ram_8f, 0x100);

    g_ram[0x8F34] = (uint8_t)(save.stage >> 8);
    g_ram[0x8F35] = (uint8_t)(save.stage & 0xFF);

    g_ram[0x8F96] = (uint8_t)(save.health >> 8);
    g_ram[0x8F97] = (uint8_t)(save.health & 0xFF);

    g_ram[0x8F98] = (uint8_t)(save.lives >> 8);
    g_ram[0x8F99] = (uint8_t)(save.lives & 0xFF);

    g_ram[0x8FB8] = (uint8_t)(save.checkpoint_x >> 8);
    g_ram[0x8FB9] = (uint8_t)(save.checkpoint_x & 0xFF);

    g_ram[0x8FBA] = (uint8_t)(save.checkpoint_y >> 8);
    g_ram[0x8FBB] = (uint8_t)(save.checkpoint_y & 0xFF);

    g_ram[0x8FB0] = (uint8_t)(save.checkpoint_mask >> 8);
    g_ram[0x8FB1] = (uint8_t)(save.checkpoint_mask & 0xFF);

    g_ram[0xEE5C] = save.flag_planted;

    // Coloca o jogo no Modo 1 (Mapa de Fases / Avião) para continuar diretamente a campanha
    g_ram[0xFF18] = 0x00;
    g_ram[0xFF19] = 0x01; // Modo 1

    LOGI(">>> SAVE NATIVO CARREGADO COM SUCESSO! Stage=%u, Health=%u, Lives=%u, Checkpoint=(%u,%u)",
         save.stage, save.health, save.lives, save.checkpoint_x, save.checkpoint_y);
    return 1;
}

#define GENESIS_WIDTH 320
#define GENESIS_HEIGHT 224

static ANativeWindow* g_native_window = NULL;
static pthread_mutex_t g_window_mutex = PTHREAD_MUTEX_INITIALIZER;
static volatile int g_running = 0;
static volatile int g_game_active = 0;
static volatile uint16_t g_pad_state = 0;
static pthread_t g_render_thread;

// Framebuffer virtual do VDP do Genesis (RGBA8888)
static uint32_t g_framebuffer[GENESIS_WIDTH * GENESIS_HEIGHT];

// Callback do Scanline Sink: o VDP do Mega Drive entrega cada linha aqui
static void genesis_native_scanline_sink(void *user, int line, const uint32_t *argb, int width) {
    if (line < 0 || line >= GENESIS_HEIGHT || !argb) return;
    uint32_t *dest_row = g_framebuffer + (line * GENESIS_WIDTH);
    int copy_w = width > GENESIS_WIDTH ? GENESIS_WIDTH : width;
    memcpy(dest_row, argb, copy_w * sizeof(uint32_t));
}

// Buffers de áudio para o mixer
#define AUDIO_ACCUM_SAMPLES 2048
static int16_t s_fm_buf[AUDIO_ACCUM_SAMPLES * 2];
static int16_t s_psg_buf[AUDIO_ACCUM_SAMPLES];

// Inicialização da máquina Genesis com a ROM embutida
static int init_quackshot_machine(const char* rom_path) {
    LOGI("Carregando ROM do Quackshot em: %s", rom_path);

    FILE *f = fopen(rom_path, "rb");
    if (!f) {
        LOGE("Falha ao abrir ROM em %s", rom_path);
        return 0;
    }

    fseek(f, 0, SEEK_END);
    long rom_size = ftell(f);
    fseek(f, 0, SEEK_SET);

    if (rom_size <= 0) {
        fclose(f);
        return 0;
    }

    uint8_t *rom_bytes = (uint8_t*)malloc(rom_size);
    if (!rom_bytes) {
        fclose(f);
        return 0;
    }

    fread(rom_bytes, 1, rom_size, f);
    fclose(f);

    LOGI("ROM carregada: %ld bytes. Inicializando hardware Mega Drive...", rom_size);

    machine_init();
    glue_init(rom_bytes, (uint32_t)rom_size);
    audio_mixer_init();
    audio_mixer_set_filter_bypass(0);

    free(rom_bytes);
    LOGI("Máquina Genesis e Quackshot inicializados com sucesso!");
    return 1;
}

// Loop de execução e renderização a 60 FPS
static void* render_loop(void* arg) {
    LOGI("Loop de renderização nativo iniciado.");

    const uint64_t FRAME_TARGET_NS = 16666667ULL; // ~60 FPS (16.666 ms)
    uint64_t next_frame_time = get_time_ns();

    while (g_running) {
        uint64_t frame_start = get_time_ns();

        if (g_game_active) {
            // Executa exatamente 1 quadro do Mega Drive (CPU m68k ARM64 + VDP + Z80)
            glue_reset_frame_sync();
            glue_run_game_frame();

            machine_set_pad_type(0, 0); // 3 botões padrão (compatível com 6 botões se configurado)
            machine_set_pad(0, g_pad_state); // Aplica botões pressionados (Gamepad / Touch)

            glue_sched_frame_begin();
            machine_run_frame(genesis_native_scanline_sink, NULL);

            // Processa o áudio do quadro
            size_t fm_n = 0, psg_n = 0;
            audio_mixer_drain(895780u, s_fm_buf, AUDIO_ACCUM_SAMPLES, &fm_n,
                              s_psg_buf, AUDIO_ACCUM_SAMPLES, &psg_n);

            glue_service_vblank();
            glue_end_of_wall_frame();

            // Hook do Autosave Nativo: quando Donald fincar a bandeira na fase
            uint8_t current_ee5c = g_ram[0xEE5C];
            if (current_ee5c != 0 && g_last_ee5c == 0) {
                LOGI("Donald fincou a bandeira de checkpoint (0xEE5C mudou para %02X)! Executando Autosave...", current_ee5c);
                save_quackshot_native_state();
            }
            g_last_ee5c = current_ee5c;

            // Hook do Continue Nativo: ao iniciar o jogo vindo do botão CONTINUE
            if (g_request_continue) {
                // Aguarda o jogo passar da rotina inicial do M68K para injetar o save
                if (g_ram[0xFF19] == 0x00 || g_ram[0xFF19] == 0x01) {
                    if (load_quackshot_native_state()) {
                        g_request_continue = 0;
                    }
                }
            }

            // Envia áudio sintetizado para OpenSL ES
            if (fm_n > 0) {
                native_audio_enqueue_samples(s_fm_buf, fm_n);
            }
        }

        // Apresenta o buffer na tela via ANativeWindow
        pthread_mutex_lock(&g_window_mutex);
        if (g_native_window != NULL && g_game_active) {
            ANativeWindow_Buffer buffer;
            if (ANativeWindow_lock(g_native_window, &buffer, NULL) == 0) {
                uint32_t* dest = (uint32_t*)buffer.bits;
                int stride = buffer.stride;

                for (int y = 0; y < GENESIS_HEIGHT && y < buffer.height; ++y) {
                    uint32_t* row_dest = dest + (y * stride);
                    const uint32_t* row_src = g_framebuffer + (y * GENESIS_WIDTH);
                    for (int x = 0; x < GENESIS_WIDTH; ++x) {
                        uint32_t px = row_src[x];
                        // Converte 0xAARRGGBB para formato nativo de tela RGBA (Little Endian: R em bits 0..7, B em bits 16..23)
                        uint32_t r = (px >> 16) & 0xFF;
                        uint32_t g = (px >> 8) & 0xFF;
                        uint32_t b = px & 0xFF;
                        row_dest[x] = (0xFF000000u) | (b << 16) | (g << 8) | r;
                    }
                }

                ANativeWindow_unlockAndPost(g_native_window);
            }
        }
        pthread_mutex_unlock(&g_window_mutex);

        // Frame pacing preciso a 60 FPS
        next_frame_time += FRAME_TARGET_NS;
        uint64_t now = get_time_ns();
        if (next_frame_time > now) {
            uint64_t sleep_ns = next_frame_time - now;
            struct timespec ts;
            ts.tv_sec = (time_t)(sleep_ns / 1000000000ULL);
            ts.tv_nsec = (long)(sleep_ns % 1000000000ULL);
            nanosleep(&ts, NULL);
        } else {
            // Se o frame atrasou, reajusta o próximo tempo alvo para evitar acúmulo
            next_frame_time = now;
        }
    }

    LOGI("Loop de renderização nativo finalizado.");
    return NULL;
}

extern "C" {

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeOnSurfaceCreated(JNIEnv* env, jobject thiz, jobject surface) {
    pthread_mutex_lock(&g_window_mutex);
    if (g_native_window != NULL) {
        ANativeWindow_release(g_native_window);
    }
    g_native_window = ANativeWindow_fromSurface(env, surface);
    ANativeWindow_setBuffersGeometry(g_native_window, GENESIS_WIDTH, GENESIS_HEIGHT, WINDOW_FORMAT_RGBA_8888);
    pthread_mutex_unlock(&g_window_mutex);

    LOGI("ANativeWindow criada: %dx%d (com.quackshot)", GENESIS_WIDTH, GENESIS_HEIGHT);

    if (!g_running) {
        g_running = 1;
        pthread_create(&g_render_thread, NULL, render_loop, NULL);
    }
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeStartGame(JNIEnv* env, jobject thiz, jstring rom_path_j) {
    const char *rom_path = env->GetStringUTFChars(rom_path_j, NULL);
    LOGI("nativeStartGame com ROM: %s", rom_path);

    native_audio_init(44100, 1024);
    if (init_quackshot_machine(rom_path)) {
        g_game_active = 1;
    }

    env->ReleaseStringUTFChars(rom_path_j, rom_path);
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeSetSavePath(JNIEnv* env, jobject thiz, jstring save_path_j) {
    const char *save_path = env->GetStringUTFChars(save_path_j, NULL);
    if (save_path) {
        snprintf(g_save_path, sizeof(g_save_path), "%s", save_path);
        LOGI("Caminho do Save Nativo configurado: %s", g_save_path);
        env->ReleaseStringUTFChars(save_path_j, save_path);
    }
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeSetRequestContinue(JNIEnv* env, jobject thiz, jboolean do_continue) {
    g_request_continue = do_continue ? 1 : 0;
    LOGI("nativeSetRequestContinue: %d", g_request_continue);
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeOnSurfaceDestroyed(JNIEnv* env, jobject thiz) {
    pthread_mutex_lock(&g_window_mutex);
    g_running = 0;
    g_game_active = 0;
    if (g_native_window != NULL) {
        ANativeWindow_release(g_native_window);
        g_native_window = NULL;
    }
    pthread_mutex_unlock(&g_window_mutex);
    native_audio_shutdown();
    LOGI("ANativeWindow liberada.");
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeSetPadState(JNIEnv* env, jobject thiz, jint mask) {
    g_pad_state = (uint16_t)mask;
}

JNIEXPORT void JNICALL
Java_com_quackshot_NativeGameView_nativeUpdateFrame(JNIEnv* env, jobject thiz, jintArray pixels) {
    jint* src = env->GetIntArrayElements(pixels, NULL);
    if (src != NULL) {
        memcpy(g_framebuffer, src, sizeof(g_framebuffer));
        env->ReleaseIntArrayElements(pixels, src, JNI_ABORT);
    }
}

}
