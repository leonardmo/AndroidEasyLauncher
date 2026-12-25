/*
 * A crash inside a C library (telephone, "Zuhören") goes to Android before anything in Kotlin hears of it, and after one crash
 * Android no longer knows its home app. So it ends here, see Safe.kt; where it broke is left in a small file.
 * Null pointers in Kotlin arrive as signals too: Android's runtime takes those out before we are asked.
 */
#include <dlfcn.h>
#include <fcntl.h>
#include <jni.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <ucontext.h>
#include <unistd.h>

static char path[256];
static int status;

static int place(char *to, size_t room, uintptr_t at) {
    Dl_info in;
    if (!dladdr((void *)at, &in) || !in.dli_fname) return snprintf(to, room, " ?");
    const char *name = strrchr(in.dli_fname, '/');
    return snprintf(to, room, " %s+0x%lx", name ? name + 1 : in.dli_fname, (unsigned long)(at - (uintptr_t)in.dli_fbase));
}

static void broke(int signal, siginfo_t *info, void *context) {
    (void)info;
    // Whatever goes wrong in here, or takes too long, ends the app as well.
    struct sigaction usual = {.sa_handler = SIG_DFL};
    sigaction(SIGALRM, &usual, NULL);
    alarm(2);
    static volatile sig_atomic_t again;
    if (!again) {
        again = 1;
        const mcontext_t *m = &((ucontext_t *)context)->uc_mcontext;
        char text[400];
        size_t n = (size_t)snprintf(text, sizeof text, "Signal %d", signal);
        n += (size_t)place(text + n, 150, m->pc);
        n += (size_t)place(text + n, 150, m->regs[30]);
        if (n > sizeof text) n = sizeof text;
        int f = open(path, O_WRONLY | O_CREAT | O_TRUNC, 0600);
        if (f >= 0) (void)!write(f, text, n);
    }
    _exit(status);
}

JNIEXPORT void JNICALL Java_de_einfach_start_Safe_watch(JNIEnv *env, jobject self, jstring file, jint code) {
    (void)self;
    status = code;
    jsize length = (*env)->GetStringUTFLength(env, file);
    if (length < (jsize)sizeof path) (*env)->GetStringUTFRegion(env, file, 0, (*env)->GetStringLength(env, file), path);
    struct sigaction ours = {.sa_sigaction = broke, .sa_flags = SA_SIGINFO | SA_ONSTACK};
    sigemptyset(&ours.sa_mask);
    const int all[] = {SIGSEGV, SIGBUS, SIGABRT, SIGILL, SIGFPE, SIGTRAP};
    for (size_t i = 0; i < sizeof all / sizeof *all; i++) sigaction(all[i], &ours, NULL);
}
