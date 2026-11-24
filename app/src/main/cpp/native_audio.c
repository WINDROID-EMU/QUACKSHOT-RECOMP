#include "native_audio.h"
#include <SLES/OpenSLES.h>
#include <SLES/OpenSLES_Android.h>
#include <android/log.h>
#include <stdlib.h>
#include <string.h>
#include <pthread.h>

#define LOG_TAG "NativeAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static SLObjectItf engineObject = NULL;
static SLEngineItf engineEngine = NULL;
static SLObjectItf outputMixObject = NULL;
static SLObjectItf bqPlayerObject = NULL;
static SLPlayItf bqPlayerPlay = NULL;
static SLAndroidSimpleBufferQueueItf bqPlayerBufferQueue = NULL;

#define AUDIO_QUEUE_BUFFERS 4
#define RING_BUF_SIZE 65536
static int16_t s_ring_buffer[RING_BUF_SIZE * 2]; // Estéreo
static size_t s_ring_write = 0;
static size_t s_ring_read = 0;
static pthread_mutex_t s_audio_mutex = PTHREAD_MUTEX_INITIALIZER;

#define CHUNK_FRAMES 512
static int16_t s_chunk_buffer[2][CHUNK_FRAMES * 2];
static int s_chunk_idx = 0;

// Callback chamado pelo driver de áudio do Android sempre que um buffer termina de tocar
static void bqPlayerCallback(SLAndroidSimpleBufferQueueItf bq, void *context) {
    pthread_mutex_lock(&s_audio_mutex);
    size_t avail = (s_ring_write >= s_ring_read) ? (s_ring_write - s_ring_read) : (RING_BUF_SIZE - s_ring_read + s_ring_write);

    int16_t* buf = s_chunk_buffer[s_chunk_idx];
    s_chunk_idx ^= 1;

    if (avail >= CHUNK_FRAMES) {
        for (size_t i = 0; i < CHUNK_FRAMES; ++i) {
            buf[i * 2 + 0] = s_ring_buffer[s_ring_read * 2 + 0];
            buf[i * 2 + 1] = s_ring_buffer[s_ring_read * 2 + 1];
            s_ring_read = (s_ring_read + 1) % RING_BUF_SIZE;
        }
    } else {
        // Se ainda não houver amostras suficientes, envia silêncio para manter o player ativo e evitar start/stop
        memset(buf, 0, CHUNK_FRAMES * 2 * sizeof(int16_t));
    }
    pthread_mutex_unlock(&s_audio_mutex);

    (*bq)->Enqueue(bq, buf, CHUNK_FRAMES * 2 * sizeof(int16_t));
}

int native_audio_init(int sample_rate, int buffer_size_frames) {
    SLresult result;

    if (sample_rate <= 0) sample_rate = 44100;

    // 1. Criar Engine OpenSL ES nativa
    result = slCreateEngine(&engineObject, 0, NULL, 0, NULL, NULL);
    if (result != SL_RESULT_SUCCESS) {
        LOGE("slCreateEngine falhou: %d", (int)result);
        return -1;
    }

    result = (*engineObject)->Realize(engineObject, SL_BOOLEAN_FALSE);
    if (result != SL_RESULT_SUCCESS) return -1;

    result = (*engineObject)->GetInterface(engineObject, SL_IID_ENGINE, &engineEngine);
    if (result != SL_RESULT_SUCCESS) return -1;

    // 2. Criar Output Mix
    result = (*engineEngine)->CreateOutputMix(engineEngine, &outputMixObject, 0, NULL, NULL);
    if (result != SL_RESULT_SUCCESS) return -1;

    result = (*outputMixObject)->Realize(outputMixObject, SL_BOOLEAN_FALSE);
    if (result != SL_RESULT_SUCCESS) return -1;

    // 3. Configurar Formato de Áudio: PCM 16-bit Little Endian Stereo
    SLDataLocator_AndroidSimpleBufferQueue loc_bufq = {
        SL_DATALOCATOR_ANDROIDSIMPLEBUFFERQUEUE,
        AUDIO_QUEUE_BUFFERS
    };

    SLuint32 sl_rate = (SLuint32)sample_rate * 1000; // mHz
    SLDataFormat_PCM format_pcm = {
        SL_DATAFORMAT_PCM,
        2, // 2 Canais (Estéreo)
        sl_rate,
        SL_PCMSAMPLEFORMAT_FIXED_16,
        SL_PCMSAMPLEFORMAT_FIXED_16,
        SL_SPEAKER_FRONT_LEFT | SL_SPEAKER_FRONT_RIGHT,
        SL_BYTEORDER_LITTLEENDIAN
    };

    SLDataSource audioSrc = {&loc_bufq, &format_pcm};

    SLDataLocator_OutputMix loc_outmix = {SL_DATALOCATOR_OUTPUTMIX, outputMixObject};
    SLDataSink audioSnk = {&loc_outmix, NULL};

    const SLInterfaceID ids[1] = {SL_IID_ANDROIDSIMPLEBUFFERQUEUE};
    const SLboolean req[1] = {SL_BOOLEAN_TRUE};

    // 4. Criar Audio Player de Baixa Latência
    result = (*engineEngine)->CreateAudioPlayer(engineEngine, &bqPlayerObject, &audioSrc, &audioSnk, 1, ids, req);
    if (result != SL_RESULT_SUCCESS) {
        LOGE("CreateAudioPlayer falhou: %d", (int)result);
        return -1;
    }

    result = (*bqPlayerObject)->Realize(bqPlayerObject, SL_BOOLEAN_FALSE);
    if (result != SL_RESULT_SUCCESS) return -1;

    result = (*bqPlayerObject)->GetInterface(bqPlayerObject, SL_IID_PLAY, &bqPlayerPlay);
    if (result != SL_RESULT_SUCCESS) return -1;

    result = (*bqPlayerObject)->GetInterface(bqPlayerObject, SL_IID_ANDROIDSIMPLEBUFFERQUEUE, &bqPlayerBufferQueue);
    if (result != SL_RESULT_SUCCESS) return -1;

    result = (*bqPlayerBufferQueue)->RegisterCallback(bqPlayerBufferQueue, bqPlayerCallback, NULL);
    if (result != SL_RESULT_SUCCESS) return -1;

    // Iniciar reprodução com buffers pré-enfileirados para fluxo contínuo
    memset(s_chunk_buffer, 0, sizeof(s_chunk_buffer));
    (*bqPlayerBufferQueue)->Enqueue(bqPlayerBufferQueue, s_chunk_buffer[0], CHUNK_FRAMES * 2 * sizeof(int16_t));
    (*bqPlayerBufferQueue)->Enqueue(bqPlayerBufferQueue, s_chunk_buffer[1], CHUNK_FRAMES * 2 * sizeof(int16_t));

    result = (*bqPlayerPlay)->SetPlayState(bqPlayerPlay, SL_PLAYSTATE_PLAYING);
    if (result != SL_RESULT_SUCCESS) return -1;

    LOGI("OpenSL ES inicializado com sucesso: %d Hz (Estéreo 16-bit)", sample_rate);
    return 0;
}

int native_audio_enqueue_samples(const int16_t* pcm_stereo_data, size_t num_frames) {
    if (!bqPlayerBufferQueue || !pcm_stereo_data || num_frames == 0) return -1;

    // Resample de 53267 Hz para 44100 Hz
    size_t out_frames = (num_frames * 44100) / 53267;
    if (out_frames == 0) return 0;

    pthread_mutex_lock(&s_audio_mutex);
    for (size_t i = 0; i < out_frames; ++i) {
        size_t src_i = (i * num_frames) / out_frames;
        s_ring_buffer[s_ring_write * 2 + 0] = pcm_stereo_data[src_i * 2 + 0];
        s_ring_buffer[s_ring_write * 2 + 1] = pcm_stereo_data[src_i * 2 + 1];
        s_ring_write = (s_ring_write + 1) % RING_BUF_SIZE;
    }
    pthread_mutex_unlock(&s_audio_mutex);

    return 0;
}

void native_audio_shutdown(void) {
    if (bqPlayerObject != NULL) {
        (*bqPlayerObject)->Destroy(bqPlayerObject);
        bqPlayerObject = NULL;
        bqPlayerPlay = NULL;
        bqPlayerBufferQueue = NULL;
    }
    if (outputMixObject != NULL) {
        (*outputMixObject)->Destroy(outputMixObject);
        outputMixObject = NULL;
    }
    if (engineObject != NULL) {
        (*engineObject)->Destroy(engineObject);
        engineObject = NULL;
        engineEngine = NULL;
    }
    LOGI("OpenSL ES finalizado.");
}
