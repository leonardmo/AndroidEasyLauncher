/*
 * "Zuhören": microphone of the tablet -> noise reduction (RNNoise) -> music channel (A2DP) of the hearing aid.
 *
 * One thread reads, cleans and writes 10 ms at a time. What is waiting to be played is the delay she hears, so it is never
 * allowed to grow: the clocks of microphone and Bluetooth drift apart, and a surplus is left out, in a pause if possible.
 */
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <jni.h>
#include <math.h>
#include <stdatomic.h>
#include <string.h>
#include <time.h>
#include "rnnoise.h"

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "Listen", __VA_ARGS__)
#define RATE 48000
#define BLOCK 480 /* 10 ms, fixed by RNNoise */

static atomic_int running;
static _Atomic float loudness; /* of what is played, 0 to 1 */

static int64_t now(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1000000000LL + t.tv_nsec;
}

static aaudio_result_t open_stream(AAudioStream **stream, aaudio_direction_t direction, int device, int kind) {
    AAudioStreamBuilder *b;
    aaudio_result_t r = AAudio_createStreamBuilder(&b);
    if (r != AAUDIO_OK) return r;
    AAudioStreamBuilder_setDirection(b, direction);
    if (device) AAudioStreamBuilder_setDeviceId(b, device);
    AAudioStreamBuilder_setSampleRate(b, RATE);
    AAudioStreamBuilder_setChannelCount(b, 1);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setSharingMode(b, AAUDIO_SHARING_MODE_EXCLUSIVE);
    if (direction == AAUDIO_DIRECTION_INPUT) AAudioStreamBuilder_setInputPreset(b, kind);
    else {
        AAudioStreamBuilder_setUsage(b, kind);
        AAudioStreamBuilder_setAllowedCapturePolicy(b, AAUDIO_ALLOW_CAPTURE_BY_NONE); /* never on the loudspeaker, see Both.kt */
    }
    r = AAudioStreamBuilder_openStream(b, stream);
    AAudioStreamBuilder_delete(b);
    if (r == AAUDIO_OK) LOG("%s: device %d, burst %d, buffer %d of %d, mode %d", direction == AAUDIO_DIRECTION_INPUT ? "microphone" : "hearing aid",
        AAudioStream_getDeviceId(*stream), AAudioStream_getFramesPerBurst(*stream), AAudioStream_getBufferSizeInFrames(*stream),
        AAudioStream_getBufferCapacityInFrames(*stream), AAudioStream_getPerformanceMode(*stream));
    return r;
}

/* When the given frame passes the microphone or the Bluetooth output, 0 if unknown. */
static int64_t passes(AAudioStream *s, int64_t frame) {
    int64_t position, time;
    if (AAudioStream_getTimestamp(s, CLOCK_MONOTONIC, &position, &time) != AAUDIO_OK) return 0;
    return time + (frame - position) * 1000000000LL / RATE;
}

/* Quiet voices louder, slowly; nothing ever above full scale. Only speech sets the gain, or noise would be pulled up. */
static float gain;
static float shape(float *x, float speech) {
    float sum = 0;
    for (int i = 0; i < BLOCK; i++) sum += x[i] * x[i];
    float level = sqrtf(sum / BLOCK);
    if (speech > 0.7f && level > 0.0005f) {
        float wanted = fminf(fmaxf(0.12f / level, 1.0f), 16.0f);
        gain += (wanted - gain) * (wanted < gain ? 0.08f : 0.01f);
    }
    for (int i = 0; i < BLOCK; i++) {
        float y = x[i] * gain, a = fabsf(y);
        x[i] = a <= 0.5f ? y : copysignf(0.5f + 0.4f * tanhf((a - 0.5f) / 0.4f), y);
    }
    return fminf(level * gain * 4, 1);
}

JNIEXPORT void JNICALL Java_de_einfach_start_Listen_halt(JNIEnv *env, jobject self) { atomic_store(&running, 0); }
JNIEXPORT jfloat JNICALL Java_de_einfach_start_Listen_loudness(JNIEnv *env, jobject self) { return atomic_load(&loudness); }
JNIEXPORT void JNICALL Java_de_einfach_start_Listen_ready(JNIEnv *env, jobject self) { atomic_store(&running, 1); }

/* Runs until halt() or an error; returns 0 or the error of AAudio. */
JNIEXPORT jint JNICALL Java_de_einfach_start_Listen_run(JNIEnv *env, jobject self, jint microphone, jint channel) {
    AAudioStream *in = NULL, *out = NULL;
    DenoiseState *model = rnnoise_create(NULL);
    float x[BLOCK], left[BLOCK];
    int fade = 0;
    gain = 4;
    aaudio_result_t r = open_stream(&out, AAUDIO_DIRECTION_OUTPUT, channel, AAUDIO_USAGE_GAME);
    if (r == AAUDIO_OK) r = open_stream(&in, AAUDIO_DIRECTION_INPUT, microphone, AAUDIO_INPUT_PRESET_VOICE_PERFORMANCE);
    if (r == AAUDIO_OK) r = AAudioStream_requestStart(out);
    if (r == AAUDIO_OK) r = AAudioStream_requestStart(in);
    if (r == AAUDIO_OK) {
        int burst = AAudioStream_getFramesPerBurst(out);
        int stock = burst < BLOCK ? BLOCK / 2 : burst, dropped = 0, slowest = 0, blocks = 0, gaps = AAudioStream_getXRunCount(out);
        while (atomic_load(&running)) {
            int n = 0;
            while (n < BLOCK && atomic_load(&running)) {
                r = AAudioStream_read(in, x + n, BLOCK - n, 100000000);
                if (r < 0) break;
                n += r;
            }
            if (r < 0 || n < BLOCK) break;
            int64_t begun = now();
            for (int i = 0; i < BLOCK; i++) x[i] *= 32768;
            float speech = rnnoise_process_frame(model, x, x);
            for (int i = 0; i < BLOCK; i++) x[i] /= 32768;
            atomic_store(&loudness, shape(x, speech));
            int took = (int) ((now() - begun) / 1000);
            if (took > slowest) slowest = took;

            int64_t waiting = AAudioStream_getFramesWritten(out) - AAudioStream_getFramesRead(out);
            int more = AAudioStream_getXRunCount(out);
            if (more > gaps && blocks > 20 && stock < 4 * burst + BLOCK) stock += burst < BLOCK ? BLOCK / 4 : burst / 2;
            gaps = more;
            if (waiting <= 0) { /* at the start, or it ran dry: silence as a reserve against the next gap */
                static const float silence[RATE / 5];
                AAudioStream_write(out, silence, stock < RATE / 5 ? stock : RATE / 5, 0);
            }
            if (waiting > stock + 2 * BLOCK || (waiting > stock + BLOCK && speech < 0.2f)) {
                /* The next one fades in over the one left out, so nothing clicks. */
                if (!fade) memcpy(left, x, sizeof x);
                fade = 1;
                dropped++;
                continue;
            }
            for (int i = 0; fade && i < BLOCK; i++) x[i] = left[i] + (x[i] - left[i]) * i / BLOCK;
            fade = 0;
            r = AAudioStream_write(out, x, BLOCK, 0);
            if (r < 0) break;
            if (++blocks % 200 == 0) {
                int64_t heard = passes(in, AAudioStream_getFramesRead(in)), played = passes(out, AAudioStream_getFramesWritten(out));
                /* From the microphone to Bluetooth, as Android reports it. The 10 ms are the model's own. */
                int delay = heard && played ? (int) ((played - heard) / 1000000) + 10 : -1;
                LOG("delay %d ms, waiting %lld ms, gaps %d, left out %d, slowest block %d us, gain %.1f, speech %.2f, level %.3f", delay,
                    (long long) waiting * 1000 / RATE, gaps, dropped, slowest, gain, speech, atomic_load(&loudness));
                slowest = 0;
            }
        }
    }
    if (in) AAudioStream_close(in);
    if (out) AAudioStream_close(out);
    rnnoise_destroy(model);
    atomic_store(&loudness, 0);
    LOG("ends: %s", r < 0 ? AAudio_convertResultToText(r) : "wanted");
    return r < 0 ? r : 0;
}
