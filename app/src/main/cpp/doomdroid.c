/*
 * doomdroid.c — Capa de plataforma de doomgeneric para Android.
 *
 * - El juego corre en un hilo propio (lo crea Kotlin y entra en nativeRun).
 * - Cada frame se copia directamente a un ANativeWindow (la Surface del
 *   SurfaceView que vive en la pantalla trasera, o en la principal como
 *   respaldo). El escalado lo hace el compositor de Android.
 * - Las teclas llegan desde el mando táctil de Kotlin a una cola protegida.
 * - stdout/stderr se redirigen a logcat (etiqueta "RearDoom").
 */

#include <jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#include "doomgeneric/doomgeneric.h"

#define LOG_TAG "RearDoom"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

/* ------------------------------------------------------------------ */
/* Ventana de salida                                                    */
/* ------------------------------------------------------------------ */

static pthread_mutex_t g_win_lock = PTHREAD_MUTEX_INITIALIZER;
static ANativeWindow *g_window = NULL;

/* ------------------------------------------------------------------ */
/* Cola de teclas                                                       */
/* ------------------------------------------------------------------ */

#define KEYQ_SIZE 256
static pthread_mutex_t g_key_lock = PTHREAD_MUTEX_INITIALIZER;
static unsigned short g_keyq[KEYQ_SIZE];
static unsigned int g_keyq_w = 0;
static unsigned int g_keyq_r = 0;

/* ------------------------------------------------------------------ */
/* Estado del hilo de juego                                             */
/* ------------------------------------------------------------------ */

static volatile int g_paused = 0;
static volatile int g_started = 0;

/* ------------------------------------------------------------------ */
/* stdout/stderr -> logcat                                              */
/* ------------------------------------------------------------------ */

static int g_log_pipe[2];

static void *log_thread(void *arg)
{
    (void)arg;
    char buf[512];
    ssize_t n;
    while ((n = read(g_log_pipe[0], buf, sizeof(buf) - 1)) > 0) {
        if (buf[n - 1] == '\n') n--;
        buf[n] = '\0';
        __android_log_write(ANDROID_LOG_INFO, LOG_TAG, buf);
    }
    return NULL;
}

static void redirect_stdio_to_logcat(void)
{
    static int done = 0;
    if (done) return;
    done = 1;
    setvbuf(stdout, NULL, _IOLBF, 0);
    setvbuf(stderr, NULL, _IONBF, 0);
    if (pipe(g_log_pipe) != 0) return;
    dup2(g_log_pipe[1], 1);
    dup2(g_log_pipe[1], 2);
    pthread_t t;
    if (pthread_create(&t, NULL, log_thread, NULL) == 0) pthread_detach(t);
}

/* ------------------------------------------------------------------ */
/* Funciones que exige doomgeneric                                      */
/* ------------------------------------------------------------------ */

void DG_Init(void)
{
    LOGI("DG_Init: %dx%d", DOOMGENERIC_RESX, DOOMGENERIC_RESY);
}

void DG_DrawFrame(void)
{
    pthread_mutex_lock(&g_win_lock);
    ANativeWindow *win = g_window;
    if (win != NULL) {
        ANativeWindow_Buffer buf;
        if (ANativeWindow_lock(win, &buf, NULL) == 0) {
            const uint32_t *src = (const uint32_t *)DG_ScreenBuffer;
            uint32_t *dst = (uint32_t *)buf.bits;
            int w = buf.width < DOOMGENERIC_RESX ? buf.width : DOOMGENERIC_RESX;
            int h = buf.height < DOOMGENERIC_RESY ? buf.height : DOOMGENERIC_RESY;
            for (int y = 0; y < h; y++) {
                const uint32_t *s = src + y * DOOMGENERIC_RESX;
                uint32_t *d = dst + y * buf.stride;
                for (int x = 0; x < w; x++) {
                    /* doomgeneric: 0x00RRGGBB  ->  RGBX_8888 (bytes R,G,B,X) */
                    uint32_t p = s[x];
                    d[x] = 0xFF000000u
                         | ((p & 0x00FF0000u) >> 16)
                         | (p & 0x0000FF00u)
                         | ((p & 0x000000FFu) << 16);
                }
            }
            ANativeWindow_unlockAndPost(win);
        }
    }
    pthread_mutex_unlock(&g_win_lock);
}

void DG_SleepMs(uint32_t ms)
{
    usleep(ms * 1000);
}

uint32_t DG_GetTicksMs(void)
{
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint32_t)(ts.tv_sec * 1000ull + ts.tv_nsec / 1000000ull);
}

int DG_GetKey(int *pressed, unsigned char *key)
{
    int got = 0;
    pthread_mutex_lock(&g_key_lock);
    if (g_keyq_r != g_keyq_w) {
        unsigned short v = g_keyq[g_keyq_r % KEYQ_SIZE];
        g_keyq_r++;
        *pressed = v >> 8;
        *key = (unsigned char)(v & 0xFF);
        got = 1;
    }
    pthread_mutex_unlock(&g_key_lock);
    return got;
}

void DG_SetWindowTitle(const char *title)
{
    LOGI("Titulo: %s", title ? title : "(null)");
}

/* ------------------------------------------------------------------ */
/* JNI                                                                  */
/* ------------------------------------------------------------------ */

#define JNI_FN(name) Java_com_alejandro_reardoom_DoomNative_##name

JNIEXPORT void JNICALL
JNI_FN(nativeSetSurface)(JNIEnv *env, jclass clazz, jobject surface)
{
    (void)clazz;
    pthread_mutex_lock(&g_win_lock);
    if (g_window != NULL) {
        ANativeWindow_release(g_window);
        g_window = NULL;
    }
    if (surface != NULL) {
        g_window = ANativeWindow_fromSurface(env, surface);
        if (g_window != NULL) {
            ANativeWindow_setBuffersGeometry(g_window, DOOMGENERIC_RESX,
                                             DOOMGENERIC_RESY,
                                             WINDOW_FORMAT_RGBX_8888);
        }
    }
    pthread_mutex_unlock(&g_win_lock);
}

JNIEXPORT void JNICALL
JNI_FN(nativeKey)(JNIEnv *env, jclass clazz, jint key, jboolean pressed)
{
    (void)env; (void)clazz;
    pthread_mutex_lock(&g_key_lock);
    if (g_keyq_w - g_keyq_r < KEYQ_SIZE) {
        g_keyq[g_keyq_w % KEYQ_SIZE] =
            (unsigned short)(((pressed ? 1 : 0) << 8) | (key & 0xFF));
        g_keyq_w++;
    }
    pthread_mutex_unlock(&g_key_lock);
}

JNIEXPORT void JNICALL
JNI_FN(nativeSetPaused)(JNIEnv *env, jclass clazz, jboolean paused)
{
    (void)env; (void)clazz;
    g_paused = paused ? 1 : 0;
}

/* Bloquea para siempre: llamar desde un hilo dedicado. */
JNIEXPORT void JNICALL
JNI_FN(nativeRun)(JNIEnv *env, jclass clazz, jstring jwad, jstring jhome)
{
    (void)clazz;
    if (g_started) return;
    g_started = 1;

    redirect_stdio_to_logcat();

    const char *wad = (*env)->GetStringUTFChars(env, jwad, NULL);
    const char *home = (*env)->GetStringUTFChars(env, jhome, NULL);

    /* doomgeneric guarda config y partidas en "." */
    if (chdir(home) != 0) LOGI("No se pudo hacer chdir a %s", home);

    /* argv debe vivir para siempre: Doom guarda los punteros. */
    static char *argv[4];
    argv[0] = strdup("reardoom");
    argv[1] = strdup("-iwad");
    argv[2] = strdup(wad);
    argv[3] = NULL;

    (*env)->ReleaseStringUTFChars(env, jwad, wad);
    (*env)->ReleaseStringUTFChars(env, jhome, home);

    LOGI("Arrancando Doom con IWAD %s", argv[2]);
    doomgeneric_Create(3, argv);

    for (;;) {
        if (g_paused) {
            usleep(50 * 1000);
            continue;
        }
        doomgeneric_Tick();
    }
}
