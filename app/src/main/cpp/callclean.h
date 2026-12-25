/* 10 ms at a time, at the 8 or 16 kHz of a telephone call; the model only knows 48 kHz. */
#include <math.h>
#include <stddef.h>
#include <string.h>

#define BLOCK 480 /* 10 ms at 48 kHz, fixed by RNNoise */
#define REACH 16  /* samples of the call on either side that a value in between is made from */
#define LATE 960  /* what the model gives back is this much older than what it was given */
#define ROOM 0.1f /* so much stays as it was: with complete silence between the words the line seems dead */

struct cleaner {
    void *(*create)(void *);
    void (*destroy)(void *);
    float (*run)(void *, float *, const float *);
    void *model;
    int n, times, taps;
    float filter[2 * REACH * 6 + 1];
    float before[2 * REACH], raw[LATE + BLOCK], cleaned[2 * REACH * 6 + BLOCK];
};

/* The other end of the line may have 8 kHz (n = 80) or 16 (n = 160). With any other nothing is cleaned. */
static void cleaner_begin(struct cleaner *c, int n) {
    if (c->model) c->destroy(c->model);
    c->model = c->run && (n == 80 || n == 160) ? c->create(NULL) : NULL;
    if (!c->model) return;
    c->n = n;
    c->times = BLOCK / n;
    c->taps = 2 * REACH * c->times + 1;
    memset(c->before, 0, sizeof c->before);
    memset(c->raw, 0, sizeof c->raw);
    memset(c->cleaned, 0, sizeof c->cleaned);
    float sum = 0, edge = 0.94f / c->times;
    for (int i = 0; i < c->taps; i++) {
        float x = (float) (i - REACH * c->times), angle = (float) M_PI * x * edge;
        float window = 0.54f + 0.46f * cosf((float) M_PI * x / (REACH * c->times + 1));
        sum += c->filter[i] = (x == 0 ? 1 : sinf(angle) / angle) * window;
    }
    for (int i = 0; i < c->taps; i++) c->filter[i] /= sum;
}

static void cleaner_run(struct cleaner *c, float *x, int n) {
    if (!c->model || n != c->n) return;
    int k = c->times, old = 2 * REACH;
    float in[2 * REACH + 160], *now = c->raw + LATE;
    memcpy(in, c->before, sizeof c->before);
    memcpy(in + old, x, (size_t) n * sizeof *x);
    memcpy(c->before, in + n, sizeof c->before);
    memmove(c->raw, c->raw + BLOCK, LATE * sizeof *now);
    for (int i = 0; i < BLOCK; i++) {
        float y = 0;
        for (int j = i % k, from = old + i / k; j < c->taps && from >= 0; j += k, from--) y += c->filter[j] * in[from];
        now[i] = y * k;
    }
    int kept = c->taps - 1;
    memmove(c->cleaned, c->cleaned + BLOCK, (size_t) kept * sizeof *x);
    float *fresh = c->cleaned + kept;
    c->run(c->model, fresh, now);
    for (int i = 0; i < BLOCK; i++) fresh[i] += ROOM * (c->raw[i] - fresh[i]);
    for (int i = 0; i < n; i++) {
        float y = 0;
        for (int j = 0; j < c->taps; j++) y += c->filter[j] * c->cleaned[kept + i * k - j];
        x[i] = fmaxf(-32768, fminf(32767, y));
    }
}
