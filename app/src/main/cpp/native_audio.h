#ifndef NATIVE_AUDIO_H
#define NATIVE_AUDIO_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

// Inicializa a engine OpenSL ES de baixa latência nativa do Android (sem SDL)
int native_audio_init(int sample_rate, int buffer_size_frames);

// Encerra a engine OpenSL ES
void native_audio_shutdown(void);

// Enfileira samples PCM 16-bit stereo direto na fila de hardware do Android
int native_audio_enqueue_samples(const int16_t* pcm_stereo_data, size_t num_frames);

#ifdef __cplusplus
}
#endif

#endif // NATIVE_AUDIO_H
