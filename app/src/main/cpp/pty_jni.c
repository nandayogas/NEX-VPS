#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <unistd.h>

static void throw_io(JNIEnv *env, const char *msg) {
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls != NULL) {
        (*env)->ThrowNew(env, cls, msg);
    }
}

static char **to_cstr_array(JNIEnv *env, jobjectArray arr) {
    jsize n = (*env)->GetArrayLength(env, arr);
    char **out = calloc((size_t)n + 1, sizeof(char *));
    if (out == NULL) {
        return NULL;
    }
    for (jsize i = 0; i < n; i++) {
        jstring s = (jstring)(*env)->GetObjectArrayElement(env, arr, i);
        const char *c = (*env)->GetStringUTFChars(env, s, NULL);
        out[i] = strdup(c);
        (*env)->ReleaseStringUTFChars(env, s, c);
        (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

static void free_cstr_array(char **arr) {
    if (arr == NULL) {
        return;
    }
    for (char **p = arr; *p != NULL; p++) {
        free(*p);
    }
    free(arr);
}

/*
 * Membuka pseudo-terminal, lalu menjalankan exe di dalamnya.
 * Mengembalikan file descriptor master. PID anak ditulis ke pidOut[0].
 */
JNIEXPORT jint JNICALL
Java_com_nexvps_app_runtime_NativePty_start(JNIEnv *env, jclass clazz,
                                            jstring jExe, jobjectArray jArgs,
                                            jobjectArray jEnv, jstring jCwd,
                                            jint rows, jint cols,
                                            jintArray jPidOut) {
    (void)clazz;

    const char *exe_ref = (*env)->GetStringUTFChars(env, jExe, NULL);
    const char *cwd_ref = (*env)->GetStringUTFChars(env, jCwd, NULL);
    char *exe = strdup(exe_ref);
    char *cwd = strdup(cwd_ref);
    (*env)->ReleaseStringUTFChars(env, jExe, exe_ref);
    (*env)->ReleaseStringUTFChars(env, jCwd, cwd_ref);

    char **argv = to_cstr_array(env, jArgs);
    char **envp = to_cstr_array(env, jEnv);
    int master = -1;
    char *slave = NULL;
    pid_t pid = -1;
    jint result = -1;

    if (exe == NULL || cwd == NULL || argv == NULL || envp == NULL) {
        throw_io(env, "Gagal mengalokasikan memori untuk proses");
        goto cleanup;
    }

    master = posix_openpt(O_RDWR | O_NOCTTY);
    if (master < 0) {
        throw_io(env, "posix_openpt gagal");
        goto cleanup;
    }
    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        throw_io(env, "grantpt/unlockpt gagal");
        goto cleanup_master;
    }

    const char *slave_name = ptsname(master);
    if (slave_name == NULL) {
        throw_io(env, "ptsname gagal");
        goto cleanup_master;
    }
    slave = strdup(slave_name);

    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short)rows;
    ws.ws_col = (unsigned short)cols;
    ioctl(master, TIOCSWINSZ, &ws);

    pid = fork();
    if (pid < 0) {
        throw_io(env, "fork gagal");
        goto cleanup_master;
    }

    if (pid == 0) {
        /* Proses anak: hanya panggil fungsi yang aman dipakai setelah fork. */
        setsid();
        int fd = open(slave, O_RDWR);
        if (fd < 0) {
            _exit(127);
        }
        ioctl(fd, TIOCSCTTY, 0);
        dup2(fd, STDIN_FILENO);
        dup2(fd, STDOUT_FILENO);
        dup2(fd, STDERR_FILENO);
        if (fd > STDERR_FILENO) {
            close(fd);
        }
        close(master);
        if (cwd[0] != '\0') {
            chdir(cwd);
        }
        execve(exe, argv, envp);
        _exit(127);
    }

    jint pid_val = (jint)pid;
    (*env)->SetIntArrayRegion(env, jPidOut, 0, 1, &pid_val);
    result = master;
    master = -1; /* kepemilikan fd pindah ke Java */
    goto cleanup;

cleanup_master:
    if (master >= 0) {
        close(master);
    }

cleanup:
    free(exe);
    free(cwd);
    free_cstr_array(argv);
    free_cstr_array(envp);
    free(slave);
    return result;
}

JNIEXPORT void JNICALL
Java_com_nexvps_app_runtime_NativePty_resize(JNIEnv *env, jclass clazz,
                                             jint fd, jint rows, jint cols) {
    (void)env;
    (void)clazz;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short)rows;
    ws.ws_col = (unsigned short)cols;
    ioctl(fd, TIOCSWINSZ, &ws);
}

JNIEXPORT jint JNICALL
Java_com_nexvps_app_runtime_NativePty_waitFor(JNIEnv *env, jclass clazz, jint pid) {
    (void)env;
    (void)clazz;
    int status = 0;
    if (waitpid((pid_t)pid, &status, 0) < 0) {
        return -1;
    }
    if (WIFEXITED(status)) {
        return WEXITSTATUS(status);
    }
    if (WIFSIGNALED(status)) {
        return 128 + WTERMSIG(status);
    }
    return -1;
}

JNIEXPORT void JNICALL
Java_com_nexvps_app_runtime_NativePty_kill(JNIEnv *env, jclass clazz,
                                           jint pid, jint sig) {
    (void)env;
    (void)clazz;
    kill((pid_t)pid, sig);
}
