/*
 * Takes the hiss of the microphone out of a landline call, with the model that also cleans "Zuhören" (RNNoise, in listen).
 *
 * It has to come after the removal of the echo, which only finds an echo nothing has been done to. So the function of the
 * library that removes it is replaced by one that calls it and then cleans what is left; callsound.c says how that works.
 */
#include <android/log.h>
#include <dlfcn.h>
#include <stdint.h>
#include "callclean.h"

typedef int32_t (*process)(void *, const float *const *, size_t, float *const *, size_t, int16_t, int32_t);

__attribute__((visibility("default")))
int32_t WebRtcAec_Process(void *aec, const float *const *near, size_t bands, float *const *out, size_t n, int16_t delay, int32_t skew) {
    static process real;
    static struct cleaner c;
    static void *last;
    if (!real) {
        void *echo = dlopen("libmswebrtc.so", RTLD_NOW), *listen = dlopen("liblisten.so", RTLD_NOW);
        if (echo) real = (process) dlsym(echo, "WebRtcAec_Process");
        if (listen) {
            c.create = (void *(*)(void *)) dlsym(listen, "rnnoise_create");
            c.destroy = (void (*)(void *)) dlsym(listen, "rnnoise_destroy");
            c.run = (float (*)(void *, float *, const float *)) dlsym(listen, "rnnoise_process_frame");
        }
        __android_log_print(ANDROID_LOG_INFO, "CallSound", "echo removal %s, noise removal %s", real ? "found" : "MISSING", c.run ? "found" : "MISSING");
        if (!real) return -1;
    }
    int32_t result = real(aec, near, bands, out, n, delay, skew);
    if (bands != 1) return result;
    if (aec != last) { cleaner_begin(&c, (int) n); last = aec; }
    cleaner_run(&c, out[0], (int) n);
    return result;
}
